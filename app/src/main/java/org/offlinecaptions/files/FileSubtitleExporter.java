package org.offlinecaptions.files;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.util.Log;

import org.offlinecaptions.R;
import org.offlinecaptions.ai.SubtitleLanguages;
import org.offlinecaptions.core.AudioPauses;
import org.offlinecaptions.core.AudioPauses.Pause;
import org.offlinecaptions.core.PauseCueSegmenter;
import org.offlinecaptions.core.PcmResampler;
import org.offlinecaptions.core.SrtBatchProcessor;
import org.offlinecaptions.core.SrtIntro;
import org.offlinecaptions.core.SrtWriter;
import org.offlinecaptions.core.SubtitleCorrector;
import org.offlinecaptions.core.SubtitleFormats;
import org.offlinecaptions.core.SubtitleLanguageDetector;
import org.offlinecaptions.core.TimedSpeechRecognizer;
import org.offlinecaptions.core.TimedSpeechRecognizer.TimedText;

import java.io.BufferedWriter;
import java.io.IOException;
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
import java.util.function.BiConsumer;
import java.util.function.LongConsumer;

final class FileSubtitleExporter {
    static final int SAMPLE_RATE = 16_000;

    record TranscribeResult(Uri documentUri, String displayName, String sourceLangTag,
                            String executionDevice, long generatedAtMs) {}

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

    static SrtIntro.Labels localizedIntroLabels(Context context) {
        return new SrtIntro.Labels(
                context.getString(R.string.srt_meta_tool),
                context.getString(R.string.srt_meta_language),
                context.getString(R.string.srt_meta_media),
                context.getString(R.string.srt_meta_model),
                context.getString(R.string.srt_meta_accel),
                context.getString(R.string.srt_meta_accel_off_cpu),
                context.getString(R.string.srt_meta_lang_joiner));
    }

    /**
     * Task 1 (TRANSCRIBE): decodes media, runs optional proofreading, detects actual source language,
     * names the output as {@code base.<srcLang>.srt} (or {@code base.srt} if language is unknown),
     * and writes clean labeled LocalCap metadata including the source video filename.
     */
    TranscribeResult exportSourceOnly(Uri media, String name, TimedSpeechRecognizer recognizer,
                                      ExportCheckpoint checkpoint, boolean pauseBased,
                                      String modelName, String modelEngine,
                                      int trackIndex, String trackLanguage, String languageHint,
                                      SubtitleCorrector proofreader, LongConsumer progress)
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
        if (checkpoint.cues == 0) {
            return null;
        }
        if (checkpoint.generatedAtMs == 0) {
            checkpoint.generatedAtMs = System.currentTimeMillis();
            checkpoint.save();
        }
        String raw = new String(Files.readAllBytes(checkpoint.srt), StandardCharsets.UTF_8);
        String body = raw;
        if (proofreader != null) {
            body = SrtBatchProcessor.correctSrt(raw, proofreader, proofreader.preferredBatchSize(), null);
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
        }
        String detectedLang = checkpoint.sourceLangTag;
        if (detectedLang == null || detectedLang.isEmpty()) {
            detectedLang = resolveSourceLanguage(trackLanguage, modelEngine, body);
            checkpoint.sourceLangTag = detectedLang;
            checkpoint.save();
        }
        String suffix = detectedLang.isEmpty() ? "" : detectedLang;
        Uri document = reserveNamed(checkpoint, name, suffix, "srt");
        SrtIntro.Metadata meta = new SrtIntro.Metadata(
                Instant.ofEpochMilli(checkpoint.generatedAtMs),
                name,
                detectedLang,
                modelName,
                checkpoint.executionDevice,
                localizedIntroLabels(context));
        try (OutputStream output = resolver.openOutputStream(document, "wt")) {
            if (output == null) throw new IOException("Could not write an SRT document");
            try (var input = new java.io.BufferedReader(new java.io.StringReader(body));
                 var text = new OutputStreamWriter(output, StandardCharsets.UTF_8)) {
                SrtIntro.write(input, text, meta);
            }
        }
        String fallback = baseFileName(name) + (suffix.isEmpty() ? ".srt" : "." + suffix + ".srt");
        return new TranscribeResult(document, displayName(resolver, document, fallback),
                detectedLang, checkpoint.executionDevice, checkpoint.generatedAtMs);
    }

    /**
     * Task 2 (TRANSLATE): translates either an upstream Task 1 SRT or an external subtitle file.
     * Supports batch-level checkpoint resume, strict retry/split recovery, BCP 47 single or
     * underscore-joined bilingual naming, and leaves external non-LocalCap subtitles untouched
     * (never injecting LocalCap metadata or deleting external inputs).
     */
    String translateSubtitle(String rawContent, Uri sourceUri, String sourceDisplayName,
                             String sourceMediaName, boolean externalSubtitle,
                             String knownSourceLang, String speechModel,
                             String executionDevice, long generatedAtMs,
                             ExportCheckpoint checkpoint, SubtitleCorrector translator,
                             String targetLangTag, boolean bilingual, boolean deleteSourceAfter,
                             BiConsumer<Integer, Integer> onCueProgress)
            throws IOException, InterruptedException {
        String asSrt = SubtitleFormats.toSrt(rawContent, sourceDisplayName);
        List<SubtitleCorrector.Cue> allCues = SrtBatchProcessor.parse(asSrt);
        if (allCues.isEmpty()) {
            throw new IOException("Empty subtitle content");
        }
        SrtIntro.StripResult stripped = SrtIntro.stripIntro(asSrt);
        boolean hasLocalCapIntro = stripped.hadIntro();
        String dialogueSrt = hasLocalCapIntro ? stripped.dialogueSrt() : asSrt;
        if (SrtBatchProcessor.parse(dialogueSrt).isEmpty()) {
            throw new IOException("Empty subtitle content");
        }

        String resolvedSourceLang = knownSourceLang == null ? "" : knownSourceLang.trim();
        if (resolvedSourceLang.isEmpty() && stripped.intro() != null
                && !stripped.intro().languageTag().isEmpty()) {
            String introLang = stripped.intro().languageTag();
            String[] split = introLang.split("[、,]");
            resolvedSourceLang = SubtitleLanguages.bcp47Tag(split[0].trim());
        }
        if (resolvedSourceLang.isEmpty()) {
            resolvedSourceLang = SubtitleLanguages.extractLanguageTagFromFileName(sourceDisplayName);
        }
        if (resolvedSourceLang.isEmpty()) {
            resolvedSourceLang = SubtitleLanguageDetector.detectBcp47(dialogueSrt);
        }

        SrtBatchProcessor.BatchCheckpoint batchCheckpoint = new SrtBatchProcessor.BatchCheckpoint() {
            @Override
            public List<String> loadCompleted() {
                return checkpoint.loadTranslatedPrefix();
            }

            @Override
            public void saveCompleted(List<String> completedTexts) throws IOException {
                checkpoint.saveTranslatedPrefix(completedTexts);
            }
        };

        String translatedDialogue = SrtBatchProcessor.correctSrtStrict(
                dialogueSrt, translator, translator.preferredBatchSize(), onCueProgress,
                batchCheckpoint, null);
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedException();
        }

        String outputText;
        if (hasLocalCapIntro && (!externalSubtitle || "srt".equals(SubtitleFormats.outputExtension(sourceDisplayName)))) {
            SrtIntro.Labels labels = localizedIntroLabels(context);
            SrtIntro.ParsedIntro prev = stripped.intro();
            Instant when = generatedAtMs > 0 ? Instant.ofEpochMilli(generatedAtMs)
                    : (prev != null && !Instant.EPOCH.equals(prev.generatedAt())
                    ? prev.generatedAt() : Instant.now());
            String media = (sourceMediaName != null && !sourceMediaName.isBlank()) ? sourceMediaName
                    : (prev != null ? prev.sourceMediaName() : "");
            String model = (speechModel != null && !speechModel.isBlank()) ? speechModel
                    : (prev != null ? prev.speechModel() : "");
            String device = (executionDevice != null && !executionDevice.isBlank()) ? executionDevice
                    : (prev != null ? prev.executionDevice() : "");
            String langDisplay = SrtIntro.formatLanguageDisplay(resolvedSourceLang, targetLangTag, bilingual, labels);
            SrtIntro.Metadata meta = new SrtIntro.Metadata(when, media, langDisplay, model, device, labels);
            outputText = SrtIntro.replaceIntro(translatedDialogue, meta);
        } else if (externalSubtitle) {
            outputText = SubtitleFormats.fromSrt(translatedDialogue, sourceDisplayName, rawContent);
        } else {
            SrtIntro.Labels labels = localizedIntroLabels(context);
            Instant when = generatedAtMs > 0 ? Instant.ofEpochMilli(generatedAtMs) : Instant.now();
            String langDisplay = SrtIntro.formatLanguageDisplay(resolvedSourceLang, targetLangTag, bilingual, labels);
            SrtIntro.Metadata meta = new SrtIntro.Metadata(when, sourceMediaName, langDisplay,
                    speechModel, executionDevice, labels);
            outputText = SrtIntro.replaceIntro(translatedDialogue, meta);
        }

        String nameSeed = (sourceMediaName != null && !sourceMediaName.isBlank())
                ? sourceMediaName : sourceDisplayName;
        String baseName = SubtitleLanguages.stripKnownLanguageSuffix(nameSeed);
        String suffix = SubtitleLanguages.buildOutputSuffix(resolvedSourceLang, targetLangTag, bilingual);
        String ext = externalSubtitle ? SubtitleFormats.outputExtension(sourceDisplayName) : "srt";
        String mime = externalSubtitle ? SubtitleFormats.mimeType(sourceDisplayName) : "application/x-subrip";
        Uri document = reserveDirect(checkpoint, baseName, suffix, ext, mime);
        try (OutputStream output = resolver.openOutputStream(document, "wt")) {
            if (output == null) throw new IOException("Could not write a subtitle document");
            output.write(outputText.getBytes(StandardCharsets.UTF_8));
        }
        checkpoint.clearTranslatedPrefix();

        // Only remove the intermediate source SRT generated by Task 1 AFTER the translation wrote cleanly.
        if (deleteSourceAfter && !externalSubtitle && sourceUri != null && !sourceUri.equals(document)) {
            if (!Thread.currentThread().isInterrupted()) {
                try {
                    DocumentsContract.deleteDocument(resolver, sourceUri);
                } catch (RuntimeException error) {
                    Log.w("LocalCapFiles", "Could not delete intermediate source SRT", error);
                }
            }
        }
        return displayName(resolver, document, baseName + "." + suffix + "." + ext);
    }

    static String resolveSourceLanguage(String trackLanguage, String modelEngine, String sampleSrt) {
        String fromTrack = SubtitleLanguageDetector.isoToDefaultBcp47(trackLanguage, sampleSrt);
        if (!fromTrack.isEmpty()) {
            return fromTrack;
        }
        if ("nemotron".equals(modelEngine) || "whisper".equals(modelEngine)) {
            return "en-US";
        }
        return SubtitleLanguageDetector.detectBcp47(sampleSrt);
    }

    private static String baseFileName(String inputName) {
        int extension = inputName.lastIndexOf('.');
        String base = extension > 0 ? inputName.substring(0, extension) : inputName;
        return base.replace('/', '_').replace('\\', '_');
    }

    private synchronized Uri reserveNamed(ExportCheckpoint checkpoint, String inputName,
                                          String suffix, String ext) throws IOException {
        return reserveDirect(checkpoint, baseFileName(inputName), suffix, ext, "application/x-subrip");
    }

    private synchronized Uri reserveDirect(ExportCheckpoint checkpoint, String rawBase,
                                           String suffix, String ext, String mime) throws IOException {
        if (checkpoint.target != null) return checkpoint.target;
        String base = rawBase.replace('/', '_').replace('\\', '_');
        String cleanSuffix = suffix == null ? "" : suffix.trim();
        String tail = cleanSuffix.isEmpty() ? "." + ext : "." + cleanSuffix + "." + ext;
        String name = base + tail;
        for (int n = 2; usedNames.contains(name.toLowerCase(Locale.ROOT)); n++) {
            name = base + (cleanSuffix.isEmpty() ? " (" + n + ")." + ext
                    : "." + cleanSuffix + " (" + n + ")." + ext);
        }
        Uri document = DocumentsContract.createDocument(resolver, directory, mime, name);
        if (document == null) throw new IOException("Could not create a subtitle document");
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
        return previous + " + " + current;
    }
}
