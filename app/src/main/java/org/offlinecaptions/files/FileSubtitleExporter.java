package org.offlinecaptions.files;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;

import org.offlinecaptions.core.PcmResampler;
import org.offlinecaptions.core.SrtWriter;
import org.offlinecaptions.recognition.SherpaSpeechRecognizer;
import org.offlinecaptions.recognition.SherpaSpeechRecognizer.TimedText;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.function.IntConsumer;

final class FileSubtitleExporter {
    static final int SAMPLE_RATE = 16_000;

    private final Context context;
    private final ContentResolver resolver;
    private final Uri directory;
    private final SherpaSpeechRecognizer recognizer;
    private final Set<String> usedNames = new HashSet<>();

    FileSubtitleExporter(Context context, Uri folder, SherpaSpeechRecognizer recognizer) throws IOException {
        this.context = context;
        this.resolver = context.getContentResolver();
        this.recognizer = recognizer;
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

    String export(Uri media, String name, IntConsumer progress) throws IOException, InterruptedException {
        Path temporary = Files.createTempFile(context.getCacheDir().toPath(), "captions-", ".srt");
        try {
            recognizer.reset();
            try (var output = Files.newBufferedWriter(temporary)) {
                SrtWriter writer = new SrtWriter(output);
                Timeline audio = new Timeline(recognizer, writer, progress);
                FileAudioDecoder.read(context, media, audio::accept);
                audio.finishRun();
                if (writer.count() == 0) {
                    return null;
                }
            }
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException();
            }
            return publish(temporary, name);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private String publish(Path content, String inputName) throws IOException {
        int extension = inputName.lastIndexOf('.');
        String base = extension > 0 ? inputName.substring(0, extension) : inputName;
        base = base.replace('/', '_').replace('\\', '_');
        String name = base + ".srt";
        for (int suffix = 2; usedNames.contains(name.toLowerCase(Locale.ROOT)); suffix++) {
            name = base + " (" + suffix + ").srt";
        }
        Uri document = DocumentsContract.createDocument(resolver, directory, "application/x-subrip", name);
        if (document == null) {
            throw new IOException("Could not create an SRT document");
        }
        try {
            try (OutputStream output = resolver.openOutputStream(document, "w")) {
                if (output == null) {
                    throw new IOException("Could not write an SRT document");
                }
                Files.copy(content, output);
            }
        } catch (IOException | RuntimeException error) {
            try {
                DocumentsContract.deleteDocument(resolver, document);
            } catch (IOException | RuntimeException cleanupError) {
                error.addSuppressed(cleanupError);
            }
            throw error;
        }
        usedNames.add(name.toLowerCase(Locale.ROOT));
        return displayName(resolver, document, name);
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
        private final SherpaSpeechRecognizer recognizer;
        private final SrtWriter output;
        private final IntConsumer progress;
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
        private int reportedProgress = -1;

        Timeline(SherpaSpeechRecognizer recognizer, SrtWriter output, IntConsumer progress) {
            this.recognizer = recognizer;
            this.output = output;
            this.progress = progress;
        }

        void accept(ByteBuffer pcm, int sampleRate, int channelCount, boolean floatPcm,
                    long presentationUs, long durationUs) throws IOException {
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
            if (durationUs > 0) {
                int percent = (int) Math.min(99, Math.max(0, expectedPts) * 100 / durationUs);
                if (percent > reportedProgress) {
                    reportedProgress = percent;
                    progress.accept(percent);
                }
            }
        }

        private void feedBlock() throws IOException {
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
            TimedText result = recognizer.completeFileSegment();
            if (!result.text().isEmpty()) {
                long start = Float.isFinite(result.firstTokenSeconds())
                        ? segmentStartUs + (long) (result.firstTokenSeconds() * 1_000_000) - 120_000
                        : segmentStartUs;
                long end = Float.isFinite(result.lastTokenSeconds())
                        ? segmentStartUs + (long) (result.lastTokenSeconds() * 1_000_000) + 450_000
                        : endUs;
                start = Math.max(segmentStartUs, Math.min(start, endUs - 1_000));
                output.append(start, Math.min(endUs, Math.max(end, start + 350_000)), result.text());
            }
            segmentStartUs = endUs;
        }
    }
}
