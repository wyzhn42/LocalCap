package org.offlinecaptions.capture;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioPlaybackCaptureConfiguration;
import android.media.AudioRecord;
import android.media.projection.MediaProjection;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;

import org.offlinecaptions.core.PcmSource;

import java.io.IOException;
import java.util.Arrays;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

public final class AndroidPlaybackSource implements PcmSource {
    private record Packet(short[] samples, long sequence, long queuedAt) {}

    private final AudioRecord audio;
    private final ArrayBlockingQueue<Packet> frames;
    private final Thread reader;
    private volatile boolean closed;
    private volatile IOException failure;
    private short[] pendingFrame;
    private int pendingOffset;
    private long expectedSequence;
    private long droppedPackets;
    private long maxQueueMillis;
    private long queueWaitSumMillis;
    private long queueWaitCount;
    private long queueWaitMaxMillis;
    private long lastPacketQueuedAt;
    private boolean discontinuity;

    private AndroidPlaybackSource(AudioRecord audio, int sampleRate, int chunkSamples, int queueMillis) {
        this.audio = audio;
        frames = new ArrayBlockingQueue<>(Math.max(1, sampleRate * queueMillis / (1000 * chunkSamples)));
        reader = new Thread(() -> record(chunkSamples), "playback-audio");
        reader.start();
    }

    public static AndroidPlaybackSource open(Context context, MediaProjection projection,
            int sampleRate, int chunkSamples, int queueMillis) throws IOException {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            throw new SecurityException("Playback capture permission was revoked");
        }
        int minimum = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT);
        if (minimum <= 0) {
            throw new IOException("Device did not accept mono playback capture at " + sampleRate + " Hz");
        }
        AudioPlaybackCaptureConfiguration capture = new AudioPlaybackCaptureConfiguration.Builder(projection)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .build();
        AudioFormat format = new AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRate)
                .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                .build();
        AudioRecord audio = new AudioRecord.Builder()
                .setAudioPlaybackCaptureConfig(capture)
                .setAudioFormat(format)
                .setBufferSizeInBytes(Math.max(minimum * 2, chunkSamples * Short.BYTES * 8))
                .build();
        try {
            audio.startRecording();
            if (audio.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
                throw new IOException("Playback capture did not enter recording state");
            }
            return new AndroidPlaybackSource(audio, sampleRate, chunkSamples, queueMillis);
        } catch (IOException | RuntimeException error) {
            audio.release();
            throw error;
        }
    }

    @Override
    public int read(short[] samples) throws IOException {
        discontinuity = false;
        if (failure != null) {
            throw failure;
        }
        if (pendingFrame == null) {
            try {
                Packet packet = frames.poll(100, TimeUnit.MILLISECONDS);
                if (packet != null) {
                    lastPacketQueuedAt = packet.queuedAt();
                    long wait = Math.max(0, SystemClock.elapsedRealtime() - packet.queuedAt());
                    maxQueueMillis = Math.max(maxQueueMillis, wait);
                    queueWaitSumMillis += wait;
                    queueWaitCount++;
                    queueWaitMaxMillis = Math.max(queueWaitMaxMillis, wait);
                    long missed = packet.sequence() - expectedSequence;
                    discontinuity = missed > 0;
                    droppedPackets += missed;
                    expectedSequence = packet.sequence() + 1;
                    pendingFrame = packet.samples();
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return 0;
            }
            pendingOffset = 0;
        }
        if (pendingFrame == null) {
            return 0;
        }
        int count = Math.min(samples.length, pendingFrame.length - pendingOffset);
        System.arraycopy(pendingFrame, pendingOffset, samples, 0, count);
        pendingOffset += count;
        if (pendingOffset == pendingFrame.length) {
            pendingFrame = null;
        }
        return count;
    }

    @Override
    public boolean hasDiscontinuity() {
        return discontinuity;
    }

    // Read on the same thread as read().
    public long lastPacketQueuedAtMillis() { return lastPacketQueuedAt; }

    public long droppedPackets() { return droppedPackets; }

    public long maxQueueMillis() { return maxQueueMillis; }

    /** Returns {avgMs, maxMs} for packets consumed since the previous call and resets the window. */
    public long[] takeQueueWaitWindow() {
        long avg = queueWaitCount == 0 ? 0 : queueWaitSumMillis / queueWaitCount;
        long max = queueWaitMaxMillis;
        queueWaitSumMillis = 0;
        queueWaitCount = 0;
        queueWaitMaxMillis = 0;
        return new long[] { avg, max };
    }

    private void record(int chunkSamples) {
        try {
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);
            } catch (SecurityException ignored) {
                // The queue still decouples audio reads from inference at normal priority.
            }
            long sequence = 0;
            while (!closed) {
                short[] frame = new short[chunkSamples];
                int count = audio.read(frame, 0, frame.length, AudioRecord.READ_BLOCKING);
                if (count < 0) {
                    if (!closed) {
                        failure = new IOException("Playback capture read failed: " + count);
                    }
                    break;
                }
                if (count == 0) {
                    Thread.sleep(10);
                    continue;
                }
                short[] samples = count == frame.length ? frame : Arrays.copyOf(frame, count);
                Packet packet = new Packet(samples, sequence++, SystemClock.elapsedRealtime());
                if (!frames.offer(packet)) {
                    // Prefer current playback if the device cannot decode the backlog in time.
                    frames.poll();
                    frames.offer(packet);
                }
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException error) {
            if (!closed) {
                failure = new IOException("Playback capture stopped", error);
            }
        } finally {
            synchronized (audio) {
                audio.release();
            }
        }
    }

    @Override
    public void close() {
        closed = true;
        synchronized (audio) {
            if (audio.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING) {
                try {
                    audio.stop();
                } catch (IllegalStateException ignored) {
                    // The platform may have stopped capture while closing the projection.
                }
            }
        }
        reader.interrupt();
        frames.clear();
        Log.d("TonSentenceAudio", "Max queue wait " + maxQueueMillis + " ms, skipped packets " + droppedPackets);
    }
}
