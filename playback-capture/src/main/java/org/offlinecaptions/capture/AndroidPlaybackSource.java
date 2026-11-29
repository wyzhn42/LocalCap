package org.offlinecaptions.capture;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioPlaybackCaptureConfiguration;
import android.media.AudioRecord;
import android.media.projection.MediaProjection;

import org.offlinecaptions.core.PcmSource;

import java.io.IOException;

public final class AndroidPlaybackSource implements PcmSource {
    private final AudioRecord audio;

    private AndroidPlaybackSource(AudioRecord audio) {
        this.audio = audio;
    }

    public static AndroidPlaybackSource open(Context context, MediaProjection projection,
            int sampleRate, int chunkSamples) throws IOException {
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
            return new AndroidPlaybackSource(audio);
        } catch (IOException | RuntimeException error) {
            audio.release();
            throw error;
        }
    }

    @Override
    public int read(short[] samples) throws IOException {
        int count = audio.read(samples, 0, samples.length, AudioRecord.READ_BLOCKING);
        if (count < 0) {
            throw new IOException("Playback capture read failed: " + count);
        }
        return count;
    }

    @Override
    public void close() {
        audio.release();
    }
}
