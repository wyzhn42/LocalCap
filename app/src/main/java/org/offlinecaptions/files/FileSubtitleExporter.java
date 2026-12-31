package org.offlinecaptions.files;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.LongConsumer;

final class FileSubtitleExporter {
    static final int SAMPLE_RATE = 16_000;

    record SourceExportResult(Uri documentUri, String fileName, String outputPath,
                              String sourceLangTag, String sourceMediaName,
                              String speechModel, String executionDevice, long generatedAtMs) {}

    private record DirectorySlot(Uri documentUri, String displayPrefix, Set<String> usedNames) {}

    private record ReservedDocument(Uri uri, String displayPrefix) {}

    private final Context context;
    private final ContentResolver resolver;
    private final Uri treeUri;
    private final DirectorySlot rootSlot;
    private final Map<String, String> existingSubdirIds = new HashMap<>();
    private final Map<String, DirectorySlot> subdirSlots = new HashMap<>();

    FileSubtitleExporter(Context context, Uri folder) throws IOException {
        this.context = context;
        this.resolver = context.getContentResolver();
        this.treeUri = folder;
        String id = DocumentsContract.getTreeDocumentId(folder);
        Uri rootDir = DocumentsContract.buildDocumentUriUsingTree(folder, id);
        Set<String> usedNames = new HashSet<>();
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(folder, id);
        try (Cursor cursor = resolver.query(children,
                new String[] {Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE},
                null, null, null)) {
            if (cursor == null) {
                throw new IOException("Output folder unavailable");
            }
            while (cursor.moveToNext()) {
                String docId = cursor.getString(0);
                String name = cursor.getString(1);
                String mime = cursor.getString(2);
                if (name != null) {
                    String key = name.toLowerCase(Locale.ROOT);
                    usedNames.add(key);
                    if (Document.MIME_TYPE_DIR.equals(mime) && docId != null) {
                        existingSubdirIds.put(key, docId);
                    }
                }
            }
        }
        this.rootSlot = new DirectorySlot(rootDir, "", usedNames);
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

    static String sanitizeFolderName(String raw) {
        if (raw == null) return "";
        String cleaned = raw.trim()
                .replaceAll("[/\\\\:*?\"<>|\\p{Cntrl}]+", "_")
                .replaceAll("^\\.+|\\.+$", "")
                .trim();
        if (cleaned.isEmpty() || ".".equals(cleaned) || "..".equals(cleaned)) {
            return "";
        }
        return cleaned;
    }

    static String resolveSubfolderName(boolean useLanguageSubfolder, String langOrSuffix) {
        return useLanguageSubfolder ? sanitizeFolderName(langOrSuffix) : "";
    }

    /**
     * Stage 1 for media inputs (TRANSCRIBE): decodes audio, runs ASR to checkpoint SRT,
     * then delegates to {@link #finalizeSourceSrt} for shared proofreading, naming, and export.
     */
    SourceExportResult exportSourceOnly(Uri media, String name, TimedSpeechRecognizer recognizer,
                                        ExportCheckpoint checkpoint, boolean pauseBased,
                                        String modelName, String modelEngine,
                                        int trackIndex, String trackLanguage, String languageHint,
                                        SubtitleCorrector proofreader, boolean useLanguageSubfolder,
                                        boolean includeIntro, LongConsumer progress)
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
        String raw = new String(Files.readAllBytes(checkpoint.srt), StandardCharsets.UTF_8);
        return finalizeSourceSrt(raw, name, false, name, modelName, modelEngine, trackLanguage,
                checkpoint.executionDevice, null, checkpoint, proofreader, useLanguageSubfolder, includeIntro);
    }

    /**
     * Stage 1 for external subtitle inputs (FORMAT): converts to canonical SRT without touching
     * the original input file, then delegates to {@link #finalizeSourceSrt}.
     */
    SourceExportResult exportSubtitleSource(String rawContent, String sourceName,
                                            ExportCheckpoint checkpoint, SubtitleCorrector proofreader,
                                            boolean useLanguageSubfolder, boolean includeIntro)
            throws IOException, InterruptedException {
        String asSrt = SubtitleFormats.toSrt(rawContent, sourceName);
        SrtIntro.StripResult stripped = SrtIntro.stripIntro(asSrt);
        List<SubtitleCorrector.Cue> cues = SrtBatchProcessor.parse(stripped.dialogueSrt());
        if (cues.isEmpty()) {
            throw new IOException("Empty subtitle content");
        }
        List<String> texts = new ArrayList<>(cues.size());
        for (SubtitleCorrector.Cue cue : cues) {
            texts.add(cue.text());
        }
        String canonical = SrtBatchProcessor.format(cues, texts);
        SrtIntro.ParsedIntro prev = stripped.intro();
        String prevMedia = prev != null ? prev.sourceMediaName() : "";
        String prevModel = prev != null ? prev.speechModel() : "";
        String prevDevice = prev != null ? prev.executionDevice() : "";
        return finalizeSourceSrt(canonical, sourceName, true, prevMedia, prevModel, "", "",
                prevDevice, prev, checkpoint, proofreader, useLanguageSubfolder, includeIntro);
    }

    private SourceExportResult finalizeSourceSrt(String canonicalDialogue, String sourceName,
                                                 boolean externalSubtitle, String sourceMediaName,
                                                 String speechModel, String modelEngine,
                                                 String trackLanguage, String executionDevice,
                                                 SrtIntro.ParsedIntro prevIntro,
                                                 ExportCheckpoint checkpoint,
                                                 SubtitleCorrector proofreader,
                                                 boolean useLanguageSubfolder,
                                                 boolean includeIntro)
            throws IOException, InterruptedException {
        if (checkpoint.generatedAtMs == 0) {
            long seed = prevIntro != null && !Instant.EPOCH.equals(prevIntro.generatedAt())
                    ? prevIntro.generatedAt().toEpochMilli() : System.currentTimeMillis();
            checkpoint.generatedAtMs = seed;
            checkpoint.save();
        }
        String body = canonicalDialogue;
        if (proofreader != null) {
            body = SrtBatchProcessor.correctSrt(canonicalDialogue, proofreader, proofreader.preferredBatchSize(), null);
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
        }
        String detectedLang = checkpoint.sourceLangTag;
        if (detectedLang == null || detectedLang.isEmpty()) {
            if (externalSubtitle) {
                if (prevIntro != null && !prevIntro.languageTag().isEmpty()) {
                    String[] split = prevIntro.languageTag().split("[、,]");
                    detectedLang = SubtitleLanguages.bcp47Tag(split[0].trim());
                }
                if (detectedLang == null || detectedLang.isEmpty()) {
                    detectedLang = SubtitleLanguages.extractLanguageTagFromFileName(sourceName);
                }
                if (detectedLang == null || detectedLang.isEmpty()) {
                    detectedLang = SubtitleLanguageDetector.detectBcp47(body);
                }
            } else {
                detectedLang = resolveSourceLanguage(trackLanguage, modelEngine, body);
            }
            checkpoint.sourceLangTag = detectedLang;
            checkpoint.save();
        }
        String rawBase = externalSubtitle
                ? SubtitleLanguages.stripKnownLanguageSuffix(sourceName) : baseFileName(sourceName);
        String suffix = detectedLang.isEmpty() ? "" : detectedLang;
        String subfolder = resolveSubfolderName(useLanguageSubfolder, detectedLang);
        ReservedDocument reserved = reserveDirect(checkpoint, rawBase, suffix, "srt", "application/x-subrip", subfolder);
        try (OutputStream output = resolver.openOutputStream(reserved.uri(), "wt")) {
            if (output == null) throw new IOException("Could not write an SRT document");
            if (includeIntro) {
                SrtIntro.Metadata meta = new SrtIntro.Metadata(
                        Instant.ofEpochMilli(checkpoint.generatedAtMs),
                        sourceMediaName,
                        detectedLang,
                        speechModel,
                        executionDevice,
                        localizedIntroLabels(context));
                try (var input = new java.io.BufferedReader(new java.io.StringReader(body));
                     var text = new OutputStreamWriter(output, StandardCharsets.UTF_8)) {
                    SrtIntro.write(input, text, meta);
                }
            } else {
                output.write(body.getBytes(StandardCharsets.UTF_8));
            }
        }
        String fallback = rawBase + (suffix.isEmpty() ? ".srt" : "." + suffix + ".srt");
        String actualName = displayName(resolver, reserved.uri(), fallback);
        String outputPath = reserved.displayPrefix() + actualName;
        return new SourceExportResult(reserved.uri(), actualName, outputPath,
                detectedLang, sourceMediaName, speechModel, executionDevice, checkpoint.generatedAtMs);
    }

    /**
     * Stage 2 (TRANSLATE): shared translation/bilingual export for Stage 1 SRT outputs (either
     * TRANSCRIBE or FORMAT). Deletes Stage 1's temporary exported SRT only when {@code deleteSourceAfter}
     * and {@code hasDependency} are both true, never touching original input subtitle files.
     */
    String translateSubtitle(String rawContent, Uri sourceUri, String sourceDisplayName,
                             String sourceMediaName, boolean hasDependency,
                             String knownSourceLang, String speechModel,
                             String executionDevice, long generatedAtMs,
                             ExportCheckpoint checkpoint, SubtitleCorrector translator,
                             String targetLangTag, boolean bilingual, boolean deleteSourceAfter,
                             boolean useLanguageSubfolder, boolean includeIntro,
                             BiConsumer<Integer, Integer> onCueProgress)
            throws IOException, InterruptedException {
        String asSrt = SubtitleFormats.toSrt(rawContent, sourceDisplayName);
        List<SubtitleCorrector.Cue> allCues = SrtBatchProcessor.parse(asSrt);
        if (allCues.isEmpty()) {
            throw new IOException("Empty subtitle content");
        }
        SrtIntro.StripResult stripped = SrtIntro.stripIntro(asSrt);
        String dialogueSrt = stripped.hadIntro() ? stripped.dialogueSrt() : asSrt;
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
        if (includeIntro) {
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
        } else {
            outputText = translatedDialogue;
        }

        String nameSeed = (sourceMediaName != null && !sourceMediaName.isBlank())
                ? sourceMediaName : sourceDisplayName;
        String baseName = SubtitleLanguages.stripKnownLanguageSuffix(nameSeed);
        String suffix = SubtitleLanguages.buildOutputSuffix(resolvedSourceLang, targetLangTag, bilingual);
        String subfolder = resolveSubfolderName(useLanguageSubfolder, suffix);
        ReservedDocument reserved = reserveDirect(checkpoint, baseName, suffix, "srt", "application/x-subrip", subfolder);
        try (OutputStream output = resolver.openOutputStream(reserved.uri(), "wt")) {
            if (output == null) throw new IOException("Could not write a subtitle document");
            output.write(outputText.getBytes(StandardCharsets.UTF_8));
        }
        checkpoint.clearTranslatedPrefix();

        // Only remove the temporary Stage 1 SRT generated in the output folder AFTER Stage 2 wrote cleanly.
        if (deleteSourceAfter && hasDependency && sourceUri != null && !sourceUri.equals(reserved.uri())) {
            if (!Thread.currentThread().isInterrupted()) {
                try {
                    DocumentsContract.deleteDocument(resolver, sourceUri);
                } catch (RuntimeException error) {
                    Log.w("LocalCapFiles", "Could not delete intermediate source SRT", error);
                }
            }
        }
        return reserved.displayPrefix()
                + displayName(resolver, reserved.uri(), baseName + "." + suffix + ".srt");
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

    private synchronized DirectorySlot resolveDirectory(String subfolderName) throws IOException {
        String clean = sanitizeFolderName(subfolderName);
        if (clean.isEmpty()) {
            return rootSlot;
        }
        String key = clean.toLowerCase(Locale.ROOT);
        DirectorySlot cached = subdirSlots.get(key);
        if (cached != null) {
            return cached;
        }
        String existingId = existingSubdirIds.get(key);
        if (existingId != null) {
            Uri subUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, existingId);
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, existingId);
            Set<String> names = new HashSet<>();
            try (Cursor cursor = resolver.query(children, new String[] {OpenableColumns.DISPLAY_NAME},
                    null, null, null)) {
                if (cursor != null) {
                    while (cursor.moveToNext()) {
                        String name = cursor.getString(0);
                        if (name != null) {
                            names.add(name.toLowerCase(Locale.ROOT));
                        }
                    }
                }
            }
            String actualName = displayName(resolver, subUri, clean);
            DirectorySlot slot = new DirectorySlot(subUri, actualName + "/", names);
            subdirSlots.put(key, slot);
            return slot;
        }
        Uri created = DocumentsContract.createDocument(resolver, rootSlot.documentUri(), Document.MIME_TYPE_DIR, clean);
        if (created == null) {
            throw new IOException("Could not create language subfolder: " + clean);
        }
        String actualName = displayName(resolver, created, clean);
        rootSlot.usedNames().add(actualName.toLowerCase(Locale.ROOT));
        DirectorySlot slot = new DirectorySlot(created, actualName + "/", new HashSet<>());
        subdirSlots.put(key, slot);
        return slot;
    }

    private synchronized ReservedDocument reserveNamed(ExportCheckpoint checkpoint, String inputName,
                                                       String suffix, String ext, String subfolderName)
            throws IOException {
        return reserveDirect(checkpoint, baseFileName(inputName), suffix, ext, "application/x-subrip", subfolderName);
    }

    private synchronized ReservedDocument reserveDirect(ExportCheckpoint checkpoint, String rawBase,
                                                        String suffix, String ext, String mime,
                                                        String subfolderName) throws IOException {
        if (checkpoint.target != null) {
            String prefix = sanitizeFolderName(subfolderName);
            return new ReservedDocument(checkpoint.target, prefix.isEmpty() ? "" : prefix + "/");
        }
        DirectorySlot slot = resolveDirectory(subfolderName);
        String base = rawBase.replace('/', '_').replace('\\', '_');
        String cleanSuffix = suffix == null ? "" : suffix.trim();
        String tail = cleanSuffix.isEmpty() ? "." + ext : "." + cleanSuffix + "." + ext;
        String name = base + tail;
        for (int n = 2; slot.usedNames().contains(name.toLowerCase(Locale.ROOT)); n++) {
            name = base + (cleanSuffix.isEmpty() ? " (" + n + ")." + ext
                    : "." + cleanSuffix + " (" + n + ")." + ext);
        }
        Uri document = DocumentsContract.createDocument(resolver, slot.documentUri(), mime, name);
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
        slot.usedNames().add(name.toLowerCase(Locale.ROOT));
        return new ReservedDocument(document, slot.displayPrefix());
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
