package org.offlinecaptions.files;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;

import org.offlinecaptions.core.AudioPauses;
import org.offlinecaptions.core.AudioPauses.Pause;
import org.offlinecaptions.core.PauseCueSegmenter;
import org.offlinecaptions.core.PcmResampler;
import org.offlinecaptions.core.SrtWriter;
import org.offlinecaptions.core.SrtIntro;
import org.offlinecaptions.core.SubtitleFormats;
import org.offlinecaptions.core.TimedSpeechRecognizer;
import org.offlinecaptions.core.TimedSpeechRecognizer.TimedText;

import java.io.IOException;
import java.io.BufferedWriter;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.LongConsumer;

final class FileSubtitleExporter {
    static final int SAMPLE_RATE = 16_000;

    private final Context context;
    private final ContentResolver resolver;
    private final Uri directory;
    private final Set<String> usedNames = new HashSet<>();

    FileSubtitleExporter(Context context, Uri folder) throws IOException {
        this.context = context;
        this.resolver = context.getContentResolver();
        String id = DocumentsContract.getTreeDocumentId(folder);
        directory = DocumentsContract.buildDocumentUriUsingTree(folder, id);
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(folder, id);
        try (Cursor cursor = resolver.query(children, new String[] {OpenableColumns.DISPLAY_NAME},
                null, null, null)) {
            if (cursor == null) {
                throw new IOException("Output folder unavailable");
            }
            while (cursor.moveToNext()) {
                String name = cursor.getString(0);
                if (name != null) {
                    usedNames.add(name.toLowerCase(Locale.ROOT));
                }
            }
        }
    }

    String export(Uri media, String name, TimedSpeechRecognizer recognizer,
                  ExportCheckpoint checkpoint, boolean pauseBased, String modelName, LongConsumer progress)
            throws IOException, InterruptedException {
        return export(media, name, recognizer, checkpoint, pauseBased, modelName, -1, null, null, progress);
    }

    String export(Uri media, String name, TimedSpeechRecognizer recognizer,
                  ExportCheckpoint checkpoint, boolean pauseBased, String modelName,
                  int trackIndex, String languageHint, LongConsumer progress)
            throws IOException, InterruptedException {
        return export(media, name, recognizer, checkpoint, pauseBased, modelName,
                trackIndex, languageHint, null, progress);
    }

    String export(Uri media, String name, TimedSpeechRecognizer recognizer,
                  ExportCheckpoint checkpoint, boolean pauseBased, String modelName,
                  int trackIndex, String languageHint,
                  org.offlinecaptions.core.SubtitleCorrector corrector, LongConsumer progress)
            throws IOException, InterruptedException {
        checkpoint.restorePrefix();
        if (!checkpoint.decoded) {
            recognizer.beginFile();
            recognizer.setLanguageHint(languageHint);
            try (var output = Files.newBufferedWriter(checkpoint.srt, StandardOpenOption.APPEND)) {
                SrtWriter writer = new SrtWriter(output, checkpoint.cues, checkpoint.lastEndMs);
                Timeline audio = new Timeline(recognizer, writer, output, checkpoint, pauseBased, progress);
                try {
                    FileAudioDecoder.read(context, media, checkpoint.nextUs, trackIndex, audio::accept);
                    if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                    audio.finishRun();
                    audio.save(true);
                } catch (InterruptedException interrupted) {
                    // Save finalized cues, never a partially decoded ASR segment.
                    Thread.interrupted();
                    try { audio.save(false); }
                    catch (IOException error) { interrupted.addSuppressed(error); }
                    finally { Thread.currentThread().interrupt(); }
                    throw interrupted;
                }
            }
        }
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
        return checkpoint.cues == 0 ? null
                : publish(checkpoint, name, modelName, checkpoint.executionDevice, corrector);
    }

    // Name reservation is the only shared part of export; audio decoding remains independent.
    private synchronized Uri reserve(ExportCheckpoint checkpoint, String inputName) throws IOException {
        if (checkpoint.target != null) return checkpoint.target;
        int extension = inputName.lastIndexOf('.');
        String base = extension > 0 ? inputName.substring(0, extension) : inputName;
        base = base.replace('/', '_').replace('\\', '_');
        String name = base + ".srt";
        for (int suffix = 2; usedNames.contains(name.toLowerCase(Locale.ROOT)); suffix++) {
            name = base + " (" + suffix + ").srt";
        }
        Uri document = DocumentsContract.createDocument(resolver, directory, "application/x-subrip", name);
        if (document == null) throw new IOException("Could not create an SRT document");
        try {
            checkpoint.target = document;
            checkpoint.save();
        } catch (IOException error) {
            checkpoint.target = null;
            try {
                DocumentsContract.deleteDocument(resolver, document);
            } catch (IOException | RuntimeException cleanup) {
                error.addSuppressed(cleanup);
            }
            throw error;
        }
        usedNames.add(name.toLowerCase(Locale.ROOT));
        return document;
    }

    private String publish(ExportCheckpoint checkpoint, String inputName, String modelName,
                           String executionDevice, org.offlinecaptions.core.SubtitleCorrector corrector)
            throws IOException, InterruptedException {
        return publish(checkpoint, inputName, modelName, executionDevice, corrector, false);
    }

    private String publish(ExportCheckpoint checkpoint, String inputName, String modelName,
                           String executionDevice, org.offlinecaptions.core.SubtitleCorrector corrector,
                           boolean requireTranslation)
            throws IOException, InterruptedException {
        if (checkpoint.generatedAtMs == 0) {
            checkpoint.generatedAtMs = System.currentTimeMillis();
            checkpoint.save();
        }
        String corrected = null;
        if (corrector != null) {
            String raw = new String(Files.readAllBytes(checkpoint.srt), StandardCharsets.UTF_8);
            if (requireTranslation) {
                corrected = org.offlinecaptions.core.SrtBatchProcessor.correctSrtStrict(raw, corrector, 16, null);
            } else {
                corrected = org.offlinecaptions.core.SrtBatchProcessor.correctSrt(raw, corrector, 16, null);
            }
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
        }
        Uri document = reserve(checkpoint, inputName);
        // Rewrite the same document on resume if interrupted during publishing.
        try (OutputStream output = resolver.openOutputStream(document, "wt")) {
            if (output == null) throw new IOException("Could not write an SRT document");
            if (corrected != null) {
                try (var input = new java.io.BufferedReader(new java.io.StringReader(corrected));
                     var text = new OutputStreamWriter(output, StandardCharsets.UTF_8)) {
                    SrtIntro.write(input, text, Instant.ofEpochMilli(checkpoint.generatedAtMs),
                            modelName, executionDevice);
                }
            } else {
                try (var input = Files.newBufferedReader(checkpoint.srt);
                     var text = new OutputStreamWriter(output, StandardCharsets.UTF_8)) {
                    SrtIntro.write(input, text, Instant.ofEpochMilli(checkpoint.generatedAtMs),
                            modelName, executionDevice);
                }
            }
        }
        return displayName(resolver, document, inputName + ".srt");
    }

    /** Writes subtitle text in the format of {@code inputName} (SRT for media inputs). */
    String writeSubtitle(ExportCheckpoint checkpoint, String inputName, String suffix, String content)
            throws IOException {
        if (checkpoint.target == null) {
            int extension = inputName.lastIndexOf('.');
            String base = extension > 0 ? inputName.substring(0, extension) : inputName;
            base = base.replace('/', '_').replace('\\', '_');
            String cleanSuffix = (suffix == null || suffix.isBlank()) ? "translated" : suffix.trim();
            String type = SubtitleFormats.outputExtension(inputName);
            String name = base + "." + cleanSuffix + "." + type;
            synchronized (this) {
                for (int n = 2; usedNames.contains(name.toLowerCase(Locale.ROOT)); n++) {
                    name = base + "." + cleanSuffix + " (" + n + ")." + type;
                }
                Uri document = DocumentsContract.createDocument(resolver, directory,
                        SubtitleFormats.mimeType(inputName), name);
                if (document == null) throw new IOException("Could not create a subtitle document");
                checkpoint.target = document;
                checkpoint.save();
                usedNames.add(name.toLowerCase(Locale.ROOT));
            }
        }
        try (OutputStream output = resolver.openOutputStream(checkpoint.target, "wt")) {
            if (output == null) throw new IOException("Could not write a subtitle document");
            output.write(content.getBytes(StandardCharsets.UTF_8));
        }
        return displayName(resolver, checkpoint.target, inputName);
    }

    /** Writes a collision-safe secondary SRT copy and records its URI on {@code checkpoint} for resume. */
    String writeCopy(ExportCheckpoint checkpoint, String inputName, String suffix, String content,
                     Instant generatedAt, String modelName, String executionDevice)
            throws IOException {
        Uri document = checkpoint.translatedTarget;
        String fallbackName = inputName;
        if (document == null) {
            int extension = inputName.lastIndexOf('.');
            String base = extension > 0 ? inputName.substring(0, extension) : inputName;
            base = base.replace('/', '_').replace('\\', '_');
            String cleanSuffix = (suffix == null || suffix.isBlank()) ? "translated" : suffix.trim();
            String name = base + "." + cleanSuffix + ".srt";
            synchronized (this) {
                for (int n = 2; usedNames.contains(name.toLowerCase(Locale.ROOT)); n++) {
                    name = base + "." + cleanSuffix + " (" + n + ").srt";
                }
                document = DocumentsContract.createDocument(resolver, directory, "application/x-subrip", name);
                if (document == null) throw new IOException("Could not create an SRT document");
                try {
                    checkpoint.translatedTarget = document;
                    checkpoint.save();
                } catch (IOException error) {
                    checkpoint.translatedTarget = null;
                    try {
                        DocumentsContract.deleteDocument(resolver, document);
                    } catch (IOException | RuntimeException cleanup) {
                        error.addSuppressed(cleanup);
                    }
                    throw error;
                }
                usedNames.add(name.toLowerCase(Locale.ROOT));
            }
            fallbackName = name;
        }
        try (OutputStream output = resolver.openOutputStream(document, "wt")) {
            if (output == null) throw new IOException("Could not write an SRT document");
            try (var input = new java.io.BufferedReader(new java.io.StringReader(content));
                 var text = new OutputStreamWriter(output, StandardCharsets.UTF_8)) {
                SrtIntro.write(input, text, generatedAt, modelName, executionDevice);
            }
        }
        return displayName(resolver, document, fallbackName);
    }

    /** Decodes media once and writes original SRT, translated SRT, or both. */
    String exportDual(Uri media, String name, TimedSpeechRecognizer recognizer,
                      ExportCheckpoint checkpoint, boolean pauseBased, String modelName,
                      int trackIndex, String languageHint,
                      boolean writeOriginal, boolean writeTranslated, String translatedSuffix,
                      org.offlinecaptions.core.SubtitleCorrector corrector,
                      org.offlinecaptions.core.SubtitleCorrector translator,
                      LongConsumer progress)
            throws IOException, InterruptedException {
        checkpoint.restorePrefix();
        if (!checkpoint.decoded) {
            recognizer.beginFile();
            recognizer.setLanguageHint(languageHint);
            try (var output = Files.newBufferedWriter(checkpoint.srt, StandardOpenOption.APPEND)) {
                SrtWriter writer = new SrtWriter(output, checkpoint.cues, checkpoint.lastEndMs);
                Timeline audio = new Timeline(recognizer, writer, output, checkpoint, pauseBased, progress);
                try {
                    FileAudioDecoder.read(context, media, checkpoint.nextUs, trackIndex, audio::accept);
                    if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                    audio.finishRun();
                    audio.save(true);
                } catch (InterruptedException interrupted) {
                    Thread.interrupted();
                    try { audio.save(false); }
                    catch (IOException error) { interrupted.addSuppressed(error); }
                    finally { Thread.currentThread().interrupt(); }
                    throw interrupted;
                }
            }
        }
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
        if (checkpoint.cues == 0) return null;
        if (writeOriginal && writeTranslated) {
            String originalName = publish(checkpoint, name, modelName, checkpoint.executionDevice, corrector, false);
            if (translator != null) {
                String raw = new String(Files.readAllBytes(checkpoint.srt), StandardCharsets.UTF_8);
                String translated = org.offlinecaptions.core.SrtBatchProcessor.correctSrtStrict(
                        raw, translator, 16, null);
                if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                String transName = writeCopy(checkpoint, name, translatedSuffix, translated,
                        Instant.ofEpochMilli(checkpoint.generatedAtMs), modelName, checkpoint.executionDevice);
                return originalName + ", " + transName;
            }
            return originalName;
        }
        if (writeTranslated) {
            return publish(checkpoint, name, modelName, checkpoint.executionDevice, translator, true);
        }
        return publish(checkpoint, name, modelName, checkpoint.executionDevice, corrector, false);
    }

    static String displayName(ContentResolver resolver, Uri uri, String fallback) {
        try (Cursor cursor = resolver.query(uri, new String[] {OpenableColumns.DISPLAY_NAME},
                null, null, null)) {
            if (cursor != null && cursor.moveToFirst() && cursor.getString(0) != null) {
                return cursor.getString(0);
            }
        } catch (RuntimeException ignored) {
            // Some document providers don't supply optional display metadata.
        }
        return fallback;
    }

    private static final class Timeline {
        private static final long DISCONTINUITY_US = 80_000;
        private final TimedSpeechRecognizer recognizer;
        private final SrtWriter output;
        private final LongConsumer progress;
        private final BufferedWriter writer;
        private final ExportCheckpoint checkpoint;
        private final long resumeUs;
        private final AudioPauses pauseDetector;
        private final short[] block = new short[SAMPLE_RATE / 10];
        private PcmResampler resampler;
        private int rate;
        private int channels;
        private boolean floats;
        private long expectedPts;
        private long originUs;
        private long samplesRead;
        private long segmentStartUs;
        private int blockSize;
        Timeline(TimedSpeechRecognizer recognizer, SrtWriter output, BufferedWriter writer,
                 ExportCheckpoint checkpoint, boolean pauseBased, LongConsumer progress) {
            this.recognizer = recognizer;
            this.output = output;
            this.writer = writer;
            this.checkpoint = checkpoint;
            pauseDetector = pauseBased ? new AudioPauses(SAMPLE_RATE) : null;
            this.progress = progress;
            resumeUs = checkpoint.nextUs;
            segmentStartUs = resumeUs;
        }

        void accept(ByteBuffer pcm, int sampleRate, int channelCount, boolean floatPcm,
                    long presentationUs, long durationUs) throws IOException {
            int frameBytes = channelCount * (floatPcm ? Float.BYTES : Short.BYTES);
            if (presentationUs < resumeUs) {
                int frames = pcm.remaining() / frameBytes;
                long skip = (long) Math.ceil((resumeUs - presentationUs) * (double) sampleRate / 1_000_000);
                if (skip >= frames) return;
                pcm.position(pcm.position() + (int) skip * frameBytes);
                presentationUs += skip * 1_000_000 / sampleRate;
            }
            if (resampler == null || rate != sampleRate || channels != channelCount || floats != floatPcm
                    || Math.abs(expectedPts - presentationUs) > DISCONTINUITY_US) {
                finishRun();
                rate = sampleRate;
                channels = channelCount;
                floats = floatPcm;
                resampler = new PcmResampler(rate, SAMPLE_RATE, channels, floats);
                originUs = presentationUs;
                segmentStartUs = originUs;
                samplesRead = 0;
            }
            int frames = pcm.remaining() / (channels * (floats ? Float.BYTES : Short.BYTES));
            expectedPts = presentationUs + frames * 1_000_000L / rate;
            short[] samples = resampler.convert(pcm);
            for (int position = 0; position < samples.length; ) {
                int count = Math.min(samples.length - position, block.length - blockSize);
                System.arraycopy(samples, position, block, blockSize, count);
                position += count;
                blockSize += count;
                if (blockSize == block.length) {
                    feedBlock();
                }
            }
            progress.accept(expectedPts);
        }

        private void feedBlock() throws IOException {
            if (pauseDetector != null) pauseDetector.accept(block, blockSize);
            samplesRead += blockSize;
            boolean endpoint = recognizer.accept(block, blockSize);
            blockSize = 0;
            if (endpoint) {
                finishSegment();
            }
        }

        void finishRun() throws IOException {
            if (blockSize > 0) {
                feedBlock();
            }
            finishSegment();
        }

        private void finishSegment() throws IOException {
            long endUs = originUs + samplesRead * 1_000_000L / SAMPLE_RATE;
            if (endUs <= segmentStartUs) {
                return;
            }
            List<Pause> pauses = pauseDetector == null ? List.of() : pauseDetector.take(segmentStartUs);
            TimedText result = recognizer.completeFileSegment();
            if (!result.text().isEmpty()) {
                long start = Float.isFinite(result.firstTokenSeconds())
                        ? segmentStartUs + (long) (result.firstTokenSeconds() * 1_000_000) - 120_000
                        : segmentStartUs;
                long end = Float.isFinite(result.lastTokenSeconds())
                        ? segmentStartUs + (long) (result.lastTokenSeconds() * 1_000_000) + 450_000
                        : endUs;
                start = Math.max(segmentStartUs, Math.min(start, endUs - 1_000));
                end = Math.min(endUs, Math.max(end, start + 350_000));
                if (pauseDetector == null) {
                    output.append(start, end, result.text());
                } else {
                    PauseCueSegmenter.append(output, start, end, segmentStartUs, result, pauses);
                }
            }
            segmentStartUs = endUs;
            if (segmentStartUs - checkpoint.nextUs >= 20_000_000L) save(false);
        }

        void save(boolean decoded) throws IOException {
            writer.flush();
            checkpoint.nextUs = Math.max(checkpoint.nextUs, segmentStartUs);
            checkpoint.cues = output.count();
            checkpoint.lastEndMs = output.lastEndMs();
            checkpoint.executionDevice = mergeExecutionDevices(checkpoint.executionDevice,
                    recognizer.exportExecutionDevice());
            checkpoint.decoded = decoded;
            checkpoint.save();
        }
    }

    static String mergeExecutionDevices(String previous, String current) {
        if (previous.equals(current) || "CPU".equals(current)) return previous;
        if ("CPU".equals(previous)) return current;
        if ("NNAPI + CPU".equals(previous) || "NNAPI + CPU".equals(current)) return "NNAPI + CPU";
        return previous + " / " + current;
    }
}
