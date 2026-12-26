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
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory fixed-window rate limits per IP:
 *  - POST /api/auth/login    : 10 failed attempts / 15 minutes (successful logins do not count)
 *  - POST /api/auth/register : 5 attempts / hour
 *  - all other /api routes   : 600 requests / 15 minutes
 */
@Component
@Order(2)
public class RateLimitFilter extends OncePerRequestFilter {

    private static final long LOGIN_WINDOW_MS = 15 * 60 * 1000L;
    private static final int LOGIN_LIMIT = 10;
    private static final long REGISTER_WINDOW_MS = 60 * 60 * 1000L;
    private static final int REGISTER_LIMIT = 5;
    private static final long API_WINDOW_MS = 15 * 60 * 1000L;
    private static final int API_LIMIT = 600;

    private static final class Window {
        long start;
        int count;
    }

    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
    private final ObjectMapper objectMapper;

    public RateLimitFilter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    private boolean acquire(String key, int limit, long windowMs) {
        long now = System.currentTimeMillis();
        Window w = windows.compute(key, (k, existing) -> {
            if (existing == null || now - existing.start >= windowMs) {
                Window fresh = new Window();
                fresh.start = now;
                fresh.count = 1;
                return fresh;
            }
            existing.count++;
            return existing;
        });
        return w.count <= limit;
    }

    private void release(String key) {
        windows.computeIfPresent(key, (k, w) -> {
            if (w.count > 0) w.count--;
            return w;
        });
    }

    private void cleanup() {
        if (windows.size() < 5000) return;
        long now = System.currentTimeMillis();
        windows.entrySet().removeIf(e -> now - e.getValue().start >= REGISTER_WINDOW_MS);
    }

    private void reject(HttpServletResponse res, String message) throws IOException {
        FilterErrors.write(res, objectMapper, 429, message, "RATE_LIMITED");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String path = req.getRequestURI();
        if (!path.startsWith("/api/")) {
            chain.doFilter(req, res);
            return;
        }
        cleanup();
        String ip = req.getRemoteAddr() == null ? "unknown" : req.getRemoteAddr();

        if (!acquire("api|" + ip, API_LIMIT, API_WINDOW_MS)) {
            reject(res, "Too many requests. Slow down and try again soon.");
            return;
        }

        String method = req.getMethod();
        if ("POST".equals(method) && "/api/auth/login".equals(path)) {
            String key = "login|" + ip;
            if (!acquire(key, LOGIN_LIMIT, LOGIN_WINDOW_MS)) {
                reject(res, "Too many sign-in attempts. Wait 15 minutes and try again.");
                return;
            }
            chain.doFilter(req, res);
            if (res.getStatus() < 400) release(key); // only failed logins count
            return;
        }

        if ("POST".equals(method) && "/api/auth/register".equals(path)) {
            if (!acquire("register|" + ip, REGISTER_LIMIT, REGISTER_WINDOW_MS)) {
                reject(res, "Too many registration attempts. Wait an hour and try again.");
                return;
            }
            chain.doFilter(req, res);
            return;
        }

        chain.doFilter(req, res);
    }
}
