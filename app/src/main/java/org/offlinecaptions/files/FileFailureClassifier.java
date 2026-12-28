package org.offlinecaptions.files;

import org.offlinecaptions.R;

import java.io.EOFException;
import java.io.FileNotFoundException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.net.UnknownServiceException;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.net.ssl.SSLException;

/** Classifies batch file export failures into concise categories for UI summaries and diagnostics. */
public final class FileFailureClassifier {
    public enum Kind {
        NONE,
        NETWORK,
        TRANSLATION,
        NO_SPEECH,
        EMPTY_SUBTITLE,
        STORAGE,
        DECODE,
        REMOVE,
        UNKNOWN
    }

    private FileFailureClassifier() {}

    static Kind classify(Throwable error, boolean inLlmPhase) {
        if (error == null) return inLlmPhase ? Kind.TRANSLATION : Kind.UNKNOWN;
        if (isNetworkError(error)) return Kind.NETWORK;
        if (inLlmPhase) return Kind.TRANSLATION;
        if (error instanceof FileNotFoundException || error instanceof SecurityException) {
            return Kind.STORAGE;
        }
        String className = error.getClass().getName();
        if (className.contains("CodecException") || className.contains("MediaExtractor")) {
            return Kind.DECODE;
        }
        String msg = lowerMessage(error);
        if (msg.contains("output folder")
                || msg.contains("could not create")
                || msg.contains("could not write")
                || msg.contains("subtitle checkpoint")
                || msg.contains("no space")
                || msg.contains("enospc")
                || msg.contains("erofs")
                || msg.contains("eacces")
                || msg.contains("enoent")
                || msg.contains("permission denied")) {
            return Kind.STORAGE;
        }
        if (msg.contains("audio track")
                || msg.contains("decoder")
                || msg.contains("pcm encoding")
                || msg.contains("decoded audio")) {
            return Kind.DECODE;
        }
        if (msg.contains("corrector unavailable")
                || msg.contains("subtitle translation batch")
                || msg.contains("invalid llm json")) {
            return Kind.TRANSLATION;
        }
        if (msg.contains("no valid srt cues") || msg.contains("empty subtitle")) {
            return Kind.EMPTY_SUBTITLE;
        }
        return Kind.UNKNOWN;
    }

    private static boolean isNetworkError(Throwable error) {
        Throwable cursor = error;
        for (int depth = 0; cursor != null && depth < 6; depth++) {
            if (cursor instanceof UnknownHostException
                    || cursor instanceof ConnectException
                    || cursor instanceof SocketTimeoutException
                    || cursor instanceof NoRouteToHostException
                    || cursor instanceof SocketException
                    || cursor instanceof SSLException
                    || cursor instanceof UnknownServiceException
                    || cursor instanceof EOFException) {
                return true;
            }
            String msg = lowerMessage(cursor);
            if (msg.contains("timed out")
                    || msg.contains("timeout")
                    || msg.contains("connection refused")
                    || msg.contains("connection reset")
                    || msg.contains("connection abort")
                    || msg.contains("network is unreachable")
                    || msg.contains("no route to host")
                    || msg.contains("unable to resolve host")
                    || msg.contains("broken pipe")
                    || msg.contains("http 429")
                    || msg.contains("http 500")
                    || msg.contains("http 502")
                    || msg.contains("http 503")
                    || msg.contains("http 504")) {
                return true;
            }
            cursor = cursor.getCause();
        }
        return false;
    }

    private static String lowerMessage(Throwable error) {
        String msg = error.getMessage();
        return msg == null ? "" : msg.toLowerCase(Locale.ROOT);
    }

    public static String diagnosticName(Kind kind) {
        return kind == null ? "unknown" : kind.name().toLowerCase(Locale.ROOT);
    }

    public static int rowMessageRes(Kind kind) {
        return switch (kind == null ? Kind.UNKNOWN : kind) {
            case NETWORK -> R.string.file_fail_network;
            case TRANSLATION -> R.string.file_translate_failed;
            case NO_SPEECH -> R.string.file_no_speech;
            case EMPTY_SUBTITLE -> R.string.file_subtitle_empty;
            case STORAGE -> R.string.file_fail_storage;
            case DECODE -> R.string.file_fail_decode;
            case REMOVE -> R.string.file_remove_failed;
            default -> R.string.file_export_failed;
        };
    }

    public static int categoryLabelRes(Kind kind) {
        return switch (kind == null ? Kind.UNKNOWN : kind) {
            case NETWORK -> R.string.file_fail_cat_network;
            case TRANSLATION -> R.string.file_fail_cat_translation;
            case NO_SPEECH -> R.string.file_fail_cat_no_speech;
            case EMPTY_SUBTITLE -> R.string.file_fail_cat_empty_subtitle;
            case STORAGE -> R.string.file_fail_cat_storage;
            case DECODE -> R.string.file_fail_cat_decode;
            case REMOVE -> R.string.file_fail_cat_remove;
            default -> R.string.file_fail_cat_unknown;
        };
    }

    /** Infers a category for failed results created without an explicit kind. */
    public static Kind resolveKind(FileSubtitleService.Result result) {
        if (result == null) return Kind.UNKNOWN;
        if (result.failureKind() != null && result.failureKind() != Kind.NONE) {
            return result.failureKind();
        }
        int msg = result.message();
        if (msg == R.string.file_fail_network) return Kind.NETWORK;
        if (msg == R.string.file_translate_failed) return Kind.TRANSLATION;
        if (msg == R.string.file_no_speech) return Kind.NO_SPEECH;
        if (msg == R.string.file_subtitle_empty) return Kind.EMPTY_SUBTITLE;
        if (msg == R.string.file_fail_storage) return Kind.STORAGE;
        if (msg == R.string.file_fail_decode) return Kind.DECODE;
        if (msg == R.string.file_remove_failed) return Kind.REMOVE;
        return Kind.UNKNOWN;
    }

    /** Counts failed items by category in stable display order. */
    public static Map<Kind, Integer> countFailures(List<FileSubtitleService.Result> results) {
        Map<Kind, Integer> counts = new EnumMap<>(Kind.class);
        if (results == null) return counts;
        for (FileSubtitleService.Result result : results) {
            if (result.step() != FileSubtitleService.Step.FAILED) continue;
            Kind kind = resolveKind(result);
            counts.put(kind, counts.getOrDefault(kind, 0) + 1);
        }
        return counts;
    }
}
