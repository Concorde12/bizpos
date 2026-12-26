package com.bizpos.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.regex.Pattern;

/**
 * Double-submit cookie CSRF protection.
 * Every POST / PUT / PATCH / DELETE under /api must send the csrf_token cookie
 * value back in the X-CSRF-Token header.
 */
@Component
@Order(3)
public class CsrfFilter extends OncePerRequestFilter {

    public static final Pattern TOKEN_PATTERN = Pattern.compile("^[a-f0-9]{64}$");
    private final ObjectMapper objectMapper;

    public CsrfFilter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String path = req.getRequestURI();
        String method = req.getMethod();
        boolean safe = "GET".equals(method) || "HEAD".equals(method) || "OPTIONS".equals(method);
        if (!path.startsWith("/api/") || safe) {
            chain.doFilter(req, res);
            return;
        }

        String cookieToken = Cookies.readCookie(req, Cookies.CSRF_COOKIE);
        String headerToken = req.getHeader("X-CSRF-Token");

        boolean valid = cookieToken != null && headerToken != null
                && TOKEN_PATTERN.matcher(cookieToken).matches()
                && MessageDigest.isEqual(cookieToken.getBytes(StandardCharsets.UTF_8),
                                         headerToken.getBytes(StandardCharsets.UTF_8));

        if (!valid) {
            FilterErrors.write(res, objectMapper, 403,
                    "Invalid or missing security token. Reload the page and try again.", "CSRF_INVALID");
            return;
        }
        chain.doFilter(req, res);
    }
}
