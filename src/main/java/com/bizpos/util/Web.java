package com.bizpos.util;

import jakarta.servlet.http.HttpServletRequest;

/** Small web helpers. */
public final class Web {

    private Web() {
    }

    public static String ip(HttpServletRequest req) {
        String ip = req.getRemoteAddr();
        return ip == null ? "unknown" : ip;
    }

    public static int parseInt(String value, int fallback) {
        if (value == null || value.isBlank()) return fallback;
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }
}
