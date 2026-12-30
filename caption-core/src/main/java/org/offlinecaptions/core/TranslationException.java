package org.offlinecaptions.core;

import java.io.EOFException;
import java.io.IOException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.Locale;

import javax.net.ssl.SSLException;

/** Typed error with an explicit user-visible error code for translation and batch tasks. */
public final class TranslationException extends IOException {
    public enum ErrorCode {
        TR_101("TR-101", true, false),
        TR_102("TR-102", true, false),
        TR_103("TR-103", true, false),
        TR_401("TR-401", false, false),
        TR_404("TR-404", false, false),
        TR_429("TR-429", true, false),
        TR_5XX("TR-5XX", true, false),
        TR_201("TR-201", false, true),
        TR_202("TR-202", false, true),
        TR_203("TR-203", false, true),
        TR_204("TR-204", false, false),
        TR_301("TR-301", false, false),
        TR_302("TR-302", false, true),
        DEP_01("DEP-01", false, false),
        ASR_01("ASR-01", false, false),
        DEC_01("DEC-01", false, false),
        IO_01("IO-01", false, false),
        DEL_01("DEL-01", false, false),
        UNKNOWN("ERR-999", false, false);

        private final String code;
        private final boolean retryable;
        private final boolean splittable;

        ErrorCode(String code, boolean retryable, boolean splittable) {
            this.code = code;
            this.retryable = retryable;
            this.splittable = splittable;
        }

        public String code() {
            return code;
        }

        public boolean retryable() {
            return retryable;
        }

        public boolean splittable() {
            return splittable;
        }

        public static ErrorCode fromCode(String value) {
            if (value == null || value.isBlank()) {
                return UNKNOWN;
            }
            for (ErrorCode item : values()) {
                if (item.code.equalsIgnoreCase(value.trim())) {
                    return item;
                }
            }
            return UNKNOWN;
        }
    }

    private final ErrorCode errorCode;
    private final int retryAfterSeconds;
    private final boolean thinkingExhausted;

    public TranslationException(ErrorCode errorCode, String message) {
        this(errorCode, message, null, 0, false);
    }

    public TranslationException(ErrorCode errorCode, String message, Throwable cause) {
        this(errorCode, message, cause, 0, false);
    }

    public TranslationException(ErrorCode errorCode, String message, int retryAfterSeconds, boolean thinkingExhausted) {
        this(errorCode, message, null, retryAfterSeconds, thinkingExhausted);
    }

    public TranslationException(ErrorCode errorCode, String message, Throwable cause,
                                int retryAfterSeconds, boolean thinkingExhausted) {
        super(message, cause);
        this.errorCode = errorCode == null ? ErrorCode.UNKNOWN : errorCode;
        this.retryAfterSeconds = Math.max(0, retryAfterSeconds);
        this.thinkingExhausted = thinkingExhausted;
    }

    public ErrorCode errorCode() {
        return errorCode;
    }

    public int retryAfterSeconds() {
        return retryAfterSeconds;
    }

    public boolean thinkingExhausted() {
        return thinkingExhausted;
    }

    public static ErrorCode extractCode(Throwable error) {
        Throwable cursor = error;
        for (int depth = 0; cursor != null && depth < 6; depth++) {
            if (cursor instanceof TranslationException typed) {
                return typed.errorCode();
            }
            if (cursor instanceof UnknownHostException
                    || cursor instanceof ConnectException
                    || cursor instanceof NoRouteToHostException) {
                return ErrorCode.TR_101;
            }
            if (cursor instanceof SocketTimeoutException) {
                return ErrorCode.TR_102;
            }
            if (cursor instanceof SSLException
                    || cursor instanceof SocketException
                    || cursor instanceof EOFException) {
                return ErrorCode.TR_103;
            }
            String msg = cursor.getMessage();
            if (msg != null) {
                String lower = msg.toLowerCase(Locale.ROOT);
                if (lower.contains("http 401") || lower.contains("http 403")) {
                    return ErrorCode.TR_401;
                }
                if (lower.contains("http 429")) {
                    return ErrorCode.TR_429;
                }
                if (lower.contains("http 408") || lower.contains("http 500")
                        || lower.contains("http 502") || lower.contains("http 503")
                        || lower.contains("http 504")) {
                    return ErrorCode.TR_5XX;
                }
                if (lower.contains("http 400") || lower.contains("http 404") || lower.contains("http 422")) {
                    return ErrorCode.TR_404;
                }
                if (lower.contains("timed out") || lower.contains("timeout")) {
                    return ErrorCode.TR_102;
                }
                if (lower.contains("unable to resolve host") || lower.contains("connection refused")
                        || lower.contains("network is unreachable") || lower.contains("no route to host")) {
                    return ErrorCode.TR_101;
                }
                if (lower.contains("connection reset") || lower.contains("connection abort")
                        || lower.contains("broken pipe")) {
                    return ErrorCode.TR_103;
                }
                if (lower.contains("invalid llm json")) {
                    return ErrorCode.TR_204;
                }
            }
            cursor = cursor.getCause();
        }
        return ErrorCode.UNKNOWN;
    }

    public static boolean isTimeout(Throwable error) {
        Throwable cursor = error;
        for (int depth = 0; cursor != null && depth < 6; depth++) {
            if (cursor instanceof SocketTimeoutException) {
                return true;
            }
            if (cursor instanceof TranslationException typed && typed.errorCode() == ErrorCode.TR_102) {
                return true;
            }
            cursor = cursor.getCause();
        }
        return false;
    }
}
