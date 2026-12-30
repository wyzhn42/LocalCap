package org.offlinecaptions.files;

import org.offlinecaptions.R;
import org.offlinecaptions.core.TranslationException;
import org.offlinecaptions.core.TranslationException.ErrorCode;

import java.io.EOFException;
import java.io.FileNotFoundException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.net.UnknownServiceException;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.net.ssl.SSLException;

/** Classifies batch task failures into categories and explicit error codes for UI summaries and diagnostics. */
public final class FileFailureClassifier {
    public enum Kind {
        NONE,
        NETWORK,
        TRANSLATION,
        DEPENDENCY,
        NO_SPEECH,
        EMPTY_SUBTITLE,
        STORAGE,
        DECODE,
        REMOVE,
        UNKNOWN
    }

    public record FailureKey(Kind kind, String code) {}

    private FileFailureClassifier() {}

    static Kind classify(Throwable error, boolean inLlmPhase) {
        if (error == null) return inLlmPhase ? Kind.TRANSLATION : Kind.UNKNOWN;
        ErrorCode typed = TranslationException.extractCode(error);
        if (typed == ErrorCode.DEP_01) return Kind.DEPENDENCY;
        if (typed == ErrorCode.ASR_01) return Kind.NO_SPEECH;
        if (typed == ErrorCode.DEC_01) return Kind.DECODE;
        if (typed == ErrorCode.IO_01) return Kind.STORAGE;
        if (typed == ErrorCode.DEL_01) return Kind.REMOVE;
        if (typed == ErrorCode.TR_101 || typed == ErrorCode.TR_102 || typed == ErrorCode.TR_103
                || typed == ErrorCode.TR_429 || typed == ErrorCode.TR_5XX) {
            return Kind.NETWORK;
        }
        if (typed == ErrorCode.TR_401 || typed == ErrorCode.TR_404
                || typed == ErrorCode.TR_201 || typed == ErrorCode.TR_202
                || typed == ErrorCode.TR_203 || typed == ErrorCode.TR_204
                || typed == ErrorCode.TR_301 || typed == ErrorCode.TR_302) {
            return Kind.TRANSLATION;
        }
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

    public static String errorCode(Throwable error, Kind kind, boolean inLlmPhase) {
        ErrorCode extracted = TranslationException.extractCode(error);
        if (extracted != ErrorCode.UNKNOWN) {
            return extracted.code();
        }
        return defaultCode(kind == null ? classify(error, inLlmPhase) : kind);
    }

    public static String defaultCode(Kind kind) {
        if (kind == null) return ErrorCode.UNKNOWN.code();
        return switch (kind) {
            case NONE -> "";
            case DEPENDENCY -> ErrorCode.DEP_01.code();
            case NO_SPEECH -> ErrorCode.ASR_01.code();
            case EMPTY_SUBTITLE -> ErrorCode.ASR_01.code();
            case DECODE -> ErrorCode.DEC_01.code();
            case STORAGE -> ErrorCode.IO_01.code();
            case REMOVE -> ErrorCode.DEL_01.code();
            case NETWORK -> ErrorCode.TR_103.code();
            case TRANSLATION -> ErrorCode.TR_203.code();
            case UNKNOWN -> ErrorCode.UNKNOWN.code();
        };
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
            case DEPENDENCY -> R.string.file_fail_dep_transcribe;
            case NO_SPEECH -> R.string.file_no_speech;
            case EMPTY_SUBTITLE -> R.string.file_subtitle_empty;
            case STORAGE -> R.string.file_fail_storage;
            case DECODE -> R.string.file_fail_decode;
            case REMOVE -> R.string.file_remove_failed;
            default -> R.string.file_export_failed;
        };
    }

    public static int rowMessageRes(String errorCode, Kind kind) {
        if (errorCode != null && !errorCode.isBlank()) {
            switch (errorCode.toUpperCase(Locale.ROOT)) {
                case "TR-101" -> { return R.string.file_fail_tr_101; }
                case "TR-102" -> { return R.string.file_fail_tr_102; }
                case "TR-103" -> { return R.string.file_fail_tr_103; }
                case "TR-401" -> { return R.string.file_fail_tr_401; }
                case "TR-404" -> { return R.string.file_fail_tr_404; }
                case "TR-429" -> { return R.string.file_fail_tr_429; }
                case "TR-5XX" -> { return R.string.file_fail_tr_5xx; }
                case "TR-201" -> { return R.string.file_fail_tr_201; }
                case "TR-202" -> { return R.string.file_fail_tr_202; }
                case "TR-203" -> { return R.string.file_fail_tr_203; }
                case "TR-204" -> { return R.string.file_fail_tr_204; }
                case "TR-301" -> { return R.string.file_fail_tr_301; }
                case "TR-302" -> { return R.string.file_fail_tr_302; }
                case "DEP-01" -> { return R.string.file_fail_dep_transcribe; }
                case "ASR-01" -> { return kind == Kind.EMPTY_SUBTITLE
                        ? R.string.file_subtitle_empty : R.string.file_no_speech; }
                case "DEC-01" -> { return R.string.file_fail_decode; }
                case "IO-01" -> { return R.string.file_fail_storage; }
                case "DEL-01" -> { return R.string.file_remove_failed; }
                default -> {}
            }
        }
        return rowMessageRes(kind);
    }

    public static int categoryLabelRes(Kind kind) {
        return switch (kind == null ? Kind.UNKNOWN : kind) {
            case NETWORK -> R.string.file_fail_cat_network;
            case TRANSLATION -> R.string.file_fail_cat_translation;
            case DEPENDENCY -> R.string.file_fail_cat_dependency;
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
        if (msg == R.string.file_fail_network
                || msg == R.string.file_fail_tr_101
                || msg == R.string.file_fail_tr_102
                || msg == R.string.file_fail_tr_103
                || msg == R.string.file_fail_tr_429
                || msg == R.string.file_fail_tr_5xx) return Kind.NETWORK;
        if (msg == R.string.file_translate_failed
                || msg == R.string.file_fail_tr_401
                || msg == R.string.file_fail_tr_404
                || msg == R.string.file_fail_tr_201
                || msg == R.string.file_fail_tr_202
                || msg == R.string.file_fail_tr_203
                || msg == R.string.file_fail_tr_204
                || msg == R.string.file_fail_tr_301
                || msg == R.string.file_fail_tr_302) return Kind.TRANSLATION;
        if (msg == R.string.file_fail_dep_transcribe) return Kind.DEPENDENCY;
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

    /** Counts failed items grouped by category and explicit error code. */
    public static Map<FailureKey, Integer> countFailuresByCode(List<FileSubtitleService.Result> results) {
        Map<FailureKey, Integer> counts = new LinkedHashMap<>();
        if (results == null) return counts;
        for (FileSubtitleService.Result result : results) {
            if (result.step() != FileSubtitleService.Step.FAILED) continue;
            Kind kind = resolveKind(result);
            String code = (result.errorCode() == null || result.errorCode().isBlank())
                    ? defaultCode(kind) : result.errorCode();
            FailureKey key = new FailureKey(kind, code);
            counts.put(key, counts.getOrDefault(key, 0) + 1);
        }
        return counts;
    }
}
