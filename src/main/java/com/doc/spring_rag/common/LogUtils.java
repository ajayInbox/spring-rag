package com.doc.spring_rag.common;

/**
 * Utility helpers for safe, consistent structured logging without leaking PII or allowing log injection.
 */
public final class LogUtils {

    private LogUtils() {
    }

    public static String maskEmail(String email) {
        if (email == null || email.isBlank()) {
            return "<empty>";
        }
        String sanitized = sanitize(email.trim());
        int at = sanitized.indexOf('@');
        if (at <= 0) {
            return "***";
        }
        String local = sanitized.substring(0, at);
        String domain = sanitized.substring(at);
        return local.charAt(0) + "***" + domain;
    }

    public static String sanitize(String value) {
        if (value == null) {
            return "";
        }
        return value.replace('\r', '_').replace('\n', '_').replace('\t', '_');
    }

    public static String shortHash(String hash) {
        if (hash == null || hash.isBlank()) {
            return "";
        }
        return hash.length() > 8 ? hash.substring(0, 8) : hash;
    }

    public static long elapsedMs(long startNanos) {
        return Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L);
    }
}
