package com.bizpos.security;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;

import java.time.Duration;

/** Auth and CSRF cookies (HttpOnly, SameSite=Strict, Secure in production). */
public final class Cookies {

    public static final String AUTH_COOKIE = "bizpos_token";
    public static final String CSRF_COOKIE = "csrf_token";

    private Cookies() {
    }

    public static void addAuthCookie(HttpServletResponse res, String token, int sessionHours, boolean secure) {
        ResponseCookie cookie = ResponseCookie.from(AUTH_COOKIE, token)
                .httpOnly(true)
                .sameSite("Strict")
                .secure(secure)
                .path("/")
                .maxAge(Duration.ofHours(sessionHours))
                .build();
        res.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    public static void clearAuthCookie(HttpServletResponse res, boolean secure) {
        ResponseCookie cookie = ResponseCookie.from(AUTH_COOKIE, "")
                .httpOnly(true)
                .sameSite("Strict")
                .secure(secure)
                .path("/")
                .maxAge(Duration.ZERO)
                .build();
        res.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    public static void addCsrfCookie(HttpServletResponse res, String token, int sessionHours, boolean secure) {
        ResponseCookie cookie = ResponseCookie.from(CSRF_COOKIE, token)
                .httpOnly(false)
                .sameSite("Strict")
                .secure(secure)
                .path("/")
                .maxAge(Duration.ofHours(sessionHours))
                .build();
        res.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    public static String readCookie(HttpServletRequest req, String name) {
        Cookie[] cookies = req.getCookies();
        if (cookies == null) return null;
        for (Cookie cookie : cookies) {
            if (name.equals(cookie.getName())) return cookie.getValue();
        }
        return null;
    }
}
