package org.offlinecaptions.files;

import android.content.Context;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.SystemClock;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class FileAudioDecoder {
    private static final long POLL_US = 10_000;
    private static final long STALL_MS = 15_000;

    record AudioTrackInfo(int index, int audioOrder, String language, int channels, int sampleRate, String mime) {}

    interface Listener {
        void onPcm(ByteBuffer pcm, int sampleRate, int channels, boolean floatPcm,
                   long presentationUs, long durationUs) throws IOException;
    }

    static List<AudioTrackInfo> audioTracks(Context context, Uri uri) throws IOException {
        MediaExtractor extractor = new MediaExtractor();
        try {
            extractor.setDataSource(context, uri, null);
            List<AudioTrackInfo> tracks = new ArrayList<>();
            int audioOrder = 0;
            for (int index = 0; index < extractor.getTrackCount(); index++) {
                MediaFormat format = extractor.getTrackFormat(index);
                String mime = format.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    String lang = format.containsKey(MediaFormat.KEY_LANGUAGE)
                            ? format.getString(MediaFormat.KEY_LANGUAGE) : "";
                    int channels = format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)
                            ? format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 0;
                    int sampleRate = format.containsKey(MediaFormat.KEY_SAMPLE_RATE)
                            ? format.getInteger(MediaFormat.KEY_SAMPLE_RATE) : 0;
                    tracks.add(new AudioTrackInfo(index, audioOrder++, normalizeLang(lang),
                            channels, sampleRate, mime));
                }
            }
            return tracks;
        } finally {
            extractor.release();
        }
    }

    static AudioTrackInfo selectTrack(Context context, Uri uri, String preference, String modelEngine)
            throws IOException {
        return selectTrack(audioTracks(context, uri), preference, modelEngine);
    }

    static AudioTrackInfo selectTrack(List<AudioTrackInfo> tracks, String preference, String modelEngine) {
        if (tracks.isEmpty()) {
            return null;
        }
        if ("first".equals(preference)) {
            return tracks.get(0);
        }
        String target = switch (preference == null ? "auto" : preference) {
            case "en", "zh", "ja", "ko" -> preference;
            default -> ("nemotron".equals(modelEngine) || "whisper".equals(modelEngine)) ? "en" : "";
        };
        if (!target.isEmpty()) {
            for (AudioTrackInfo track : tracks) {
                if (target.equals(canonicalIso2(track.language()))) {
                    return track;
                }
            }
        }
        return tracks.get(0);
    }

    static String qwenLanguageHint(String trackLanguage) {
        return switch (canonicalIso2(trackLanguage)) {
            case "en" -> "English";
            case "zh" -> "Chinese";
            case "yue" -> "Cantonese";
            case "ja" -> "Japanese";
            case "ko" -> "Korean";
            case "fr" -> "French";
            case "de" -> "German";
            case "es" -> "Spanish";
            case "ru" -> "Russian";
            case "ar" -> "Arabic";
            case "pt" -> "Portuguese";
            case "it" -> "Italian";
            case "vi" -> "Vietnamese";
            case "th" -> "Thai";
            case "id" -> "Indonesian";
            case "hi" -> "Hindi";
            case "tr" -> "Turkish";
            default -> null;
        };
    }

    static String canonicalIso2(String raw) {
        String code = normalizeLang(raw);
        if (code.isEmpty() || "und".equals(code)) {
            return "";
        }
        int sep = code.indexOf('-');
        if (sep > 0) {
            code = code.substring(0, sep);
        }
        sep = code.indexOf('_');
        if (sep > 0) {
            code = code.substring(0, sep);
        }
        return switch (code) {
            case "en", "eng" -> "en";
            case "zh", "zho", "chi", "cmn" -> "zh";
            case "yue" -> "yue";
            case "ja", "jpn" -> "ja";
            case "ko", "kor" -> "ko";
            case "fr", "fra", "fre" -> "fr";
            case "de", "deu", "ger" -> "de";
            case "es", "spa" -> "es";
            case "ru", "rus" -> "ru";
            case "ar", "ara" -> "ar";
            case "pt", "por" -> "pt";
            case "it", "ita" -> "it";
            case "vi", "vie" -> "vi";
            case "th", "tha" -> "th";
            case "id", "ind" -> "id";
            case "hi", "hin" -> "hi";
            case "tr", "tur" -> "tr";
            default -> code;
        };
    }

    private static String normalizeLang(String lang) {
        return lang == null ? "" : lang.trim().toLowerCase(Locale.ROOT);
    }

    static void read(Context context, Uri uri, long resumeUs, Listener listener) throws IOException, InterruptedException {
        read(context, uri, resumeUs, -1, listener);
    }

    static void read(Context context, Uri uri, long resumeUs, int preferredTrackIndex, Listener listener)
            throws IOException, InterruptedException {
        MediaExtractor extractor = new MediaExtractor();
        try {
            extractor.setDataSource(context, uri, null);
            int fallbackIndex = -1;
            MediaFormat fallbackFormat = null;
            String fallbackMime = null;
            for (int index = 0; index < extractor.getTrackCount(); index++) {
                MediaFormat format = extractor.getTrackFormat(index);
                String mime = format.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    if (preferredTrackIndex < 0 || index == preferredTrackIndex) {
                        extractor.selectTrack(index);
                        if (resumeUs > 0) extractor.seekTo(Math.max(0, resumeUs - 500_000), MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
                        decode(extractor, format, mime, listener);
                        return;
                    }
                    if (fallbackIndex < 0) {
                        fallbackIndex = index;
                        fallbackFormat = format;
                        fallbackMime = mime;
                    }
                }
            }
            if (fallbackIndex >= 0) {
                extractor.selectTrack(fallbackIndex);
                if (resumeUs > 0) extractor.seekTo(Math.max(0, resumeUs - 500_000), MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
                decode(extractor, fallbackFormat, fallbackMime, listener);
                return;
            }
            throw new IOException("Media file contains no audio track");
        } finally {
            extractor.release();
        }
    }

    static long durationUs(Context context, Uri uri) throws IOException {
        return durationUs(context, uri, -1);
    }

    static long durationUs(Context context, Uri uri, int preferredTrackIndex) throws IOException {
        MediaExtractor extractor = new MediaExtractor();
        try {
            extractor.setDataSource(context, uri, null);
            long fallbackDuration = -1;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat format = extractor.getTrackFormat(i);
                String mime = format.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    long duration = format.containsKey(MediaFormat.KEY_DURATION)
                            ? format.getLong(MediaFormat.KEY_DURATION) : 0;
                    if (preferredTrackIndex < 0 || i == preferredTrackIndex) {
                        return duration;
                    }
                    if (fallbackDuration < 0) {
                        fallbackDuration = duration;
                    }
                }
            }
            return Math.max(0, fallbackDuration);
        } finally {
            extractor.release();
        }
    }

    private static void decode(MediaExtractor extractor, MediaFormat format, String mime,
                               Listener listener) throws IOException, InterruptedException {
        long durationUs = format.containsKey(MediaFormat.KEY_DURATION)
                ? format.getLong(MediaFormat.KEY_DURATION) : 0;
        MediaCodec codec = MediaCodec.createDecoderByType(mime);
        try {
            if (!MediaFormat.MIMETYPE_AUDIO_RAW.equals(mime)) {
                format.setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT);
            }
            codec.configure(format, null, null, 0);
            codec.start();
            pump(extractor, codec, listener, durationUs);
        } finally {
            codec.release();
        }
    }

    private static void pump(MediaExtractor extractor, MediaCodec codec, Listener listener, long durationUs)
            throws IOException, InterruptedException {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        MediaFormat outputFormat = null;
        boolean inputEnded = false;
        long lastOutput = SystemClock.elapsedRealtime();
        while (!Thread.currentThread().isInterrupted()) {
            for (int queued = 0; !inputEnded && queued < 8; queued++) {
                int input = codec.dequeueInputBuffer(0);
                if (input < 0) break;
                inputEnded = queueInput(extractor, codec, input);
            }
            int output = codec.dequeueOutputBuffer(info, POLL_US);
            if (output == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                outputFormat = codec.getOutputFormat();
            } else if (output >= 0) {
                try {
                    if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        ByteBuffer pcm = codec.getOutputBuffer(output);
                        if (pcm == null) {
                            throw new IOException("Missing decoded audio buffer");
                        }
                        pcm.position(info.offset).limit(info.offset + info.size);
                        deliver(pcm, outputFormat == null ? codec.getOutputFormat(output) : outputFormat,
                                listener, info.presentationTimeUs, durationUs);
                    }
                } finally {
                    codec.releaseOutputBuffer(output, false);
                }
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    return;
                }
                lastOutput = SystemClock.elapsedRealtime();
            } else if (SystemClock.elapsedRealtime() - lastOutput >= STALL_MS) {
                throw new IOException("Audio decoder stopped producing samples");
            }
        }
        throw new InterruptedException();
    }

    private static boolean queueInput(MediaExtractor extractor, MediaCodec codec, int input) throws IOException {
        ByteBuffer data = codec.getInputBuffer(input);
        if (data == null) {
            throw new IOException("Missing decoder input buffer");
        }
        data.clear();
        int size = extractor.readSampleData(data, 0);
        if (size < 0) {
            codec.queueInputBuffer(input, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
            return true;
        }
        codec.queueInputBuffer(input, 0, size, extractor.getSampleTime(), 0);
        extractor.advance();
        return false;
    }

    private static void deliver(ByteBuffer pcm, MediaFormat format, Listener listener,
                                long presentationUs, long durationUs) throws IOException {
        int encoding = format.containsKey(MediaFormat.KEY_PCM_ENCODING)
                ? format.getInteger(MediaFormat.KEY_PCM_ENCODING) : AudioFormat.ENCODING_PCM_16BIT;
        if (encoding != AudioFormat.ENCODING_PCM_16BIT && encoding != AudioFormat.ENCODING_PCM_FLOAT) {
            throw new IOException("Unsupported PCM encoding: " + encoding);
        }
        listener.onPcm(pcm.order(ByteOrder.nativeOrder()), format.getInteger(MediaFormat.KEY_SAMPLE_RATE),
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT), encoding == AudioFormat.ENCODING_PCM_FLOAT,
                presentationUs, durationUs);
    }
}
