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

final class FileAudioDecoder {
    private static final long POLL_US = 10_000;
    private static final long STALL_MS = 15_000;

    interface Listener {
        void onPcm(ByteBuffer pcm, int sampleRate, int channels, boolean floatPcm,
                   long presentationUs, long durationUs) throws IOException;
    }

    static void read(Context context, Uri uri, long resumeUs, Listener listener) throws IOException, InterruptedException {
        MediaExtractor extractor = new MediaExtractor();
        try {
            extractor.setDataSource(context, uri, null);
            for (int index = 0; index < extractor.getTrackCount(); index++) {
                MediaFormat format = extractor.getTrackFormat(index);
                String mime = format.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    extractor.selectTrack(index);
                    if (resumeUs > 0) extractor.seekTo(Math.max(0, resumeUs - 500_000), MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
                    decode(extractor, format, mime, listener);
                    return;
                }
            }
            throw new IOException("Media file contains no audio track");
        } finally {
            extractor.release();
        }
    }

    static long durationUs(Context context, Uri uri) throws IOException {
        MediaExtractor extractor = new MediaExtractor();
        try {
            extractor.setDataSource(context, uri, null);
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat format = extractor.getTrackFormat(i);
                String mime = format.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    return format.containsKey(MediaFormat.KEY_DURATION) ? format.getLong(MediaFormat.KEY_DURATION) : 0;
                }
            }
            return 0;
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
