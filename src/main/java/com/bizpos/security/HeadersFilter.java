package com.bizpos.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * Security headers for every response, and the frontend static files.
 * The CSP allows only same-origin scripts and styles, so no inline script can run.
 *
 * Frontend files (HTML, JS, CSS) are written here with Cache-Control: no-store and
 * without Last-Modified or ETag. The hosting file system gives every file the same
 * fixed timestamp, so Spring's static handler answered conditional requests with
 * "304 Not Modified" and phones kept an old page after a new deploy.
 */
@Component
@Order(1)
public class HeadersFilter extends OncePerRequestFilter {

    private static final String CSP = "default-src 'self'; script-src 'self'; style-src 'self'; "
            + "img-src 'self' data:; font-src 'self'; connect-src 'self'; object-src 'none'; "
            + "frame-ancestors 'none'; base-uri 'self'; form-action 'self'";

    private static final Map<String, String> TYPES = Map.ofEntries(
            Map.entry("html", "text/html; charset=UTF-8"),
            Map.entry("js", "text/javascript; charset=UTF-8"),
            Map.entry("css", "text/css; charset=UTF-8"),
            Map.entry("json", "application/json; charset=UTF-8"),
            Map.entry("txt", "text/plain; charset=UTF-8"),
            Map.entry("svg", "image/svg+xml"),
            Map.entry("png", "image/png"),
            Map.entry("jpg", "image/jpeg"),
            Map.entry("jpeg", "image/jpeg"),
            Map.entry("webp", "image/webp"),
            Map.entry("gif", "image/gif"),
            Map.entry("ico", "image/x-icon"),
            Map.entry("woff2", "font/woff2"));

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        res.setHeader("Content-Security-Policy", CSP);
        res.setHeader("X-Content-Type-Options", "nosniff");
        res.setHeader("X-Frame-Options", "DENY");
        res.setHeader("Referrer-Policy", "no-referrer");
        res.setHeader("Permissions-Policy", "camera=(), microphone=(), geolocation=()");

        String uri = req.getRequestURI();
        if (uri.equals("/api") || uri.startsWith("/api/")) {
            res.setHeader("Cache-Control", "no-store");
            chain.doFilter(req, res);
            return;
        }

        String method = req.getMethod();
        if ("GET".equals(method) || "HEAD".equals(method)) {
            serveStatic(uri, req, res);
            return;
        }
        chain.doFilter(req, res);
    }

    /** Send a file from public/ (disk) or classpath:/static/ with no caching headers. */
    private void serveStatic(String uri, HttpServletRequest req, HttpServletResponse res) throws IOException {
        res.setHeader("Cache-Control", "no-store, no-cache, must-revalidate");
        res.setHeader("Pragma", "no-cache");

        String path = uri.equals("/") ? "/index.html" : uri;
        // Only plain file paths: no "..", no backslash, no odd characters.
        if (!path.matches("^/[A-Za-z0-9._/-]+$") || path.contains("..") || path.contains("//")) {
            notFound(res);
            return;
        }

        String ext = "";
        int dot = path.lastIndexOf('.');
        if (dot > 0 && dot < path.length() - 1) ext = path.substring(dot + 1).toLowerCase();
        String type = TYPES.get(ext);
        if (type == null) {
            notFound(res);
            return;
        }

        byte[] body = readFile(path);
        if (body == null) {
            notFound(res);
            return;
        }
        res.setStatus(200);
        res.setContentType(type);
        res.setContentLength(body.length);
        if (!"HEAD".equals(req.getMethod())) {
            res.getOutputStream().write(body);
        }
    }

    private static byte[] readFile(String path) throws IOException {
        // Local run: public/ on disk. Packaged jar: classpath:/static/.
        Path root = Path.of("public").toAbsolutePath().normalize();
        Path disk = root.resolve(path.substring(1)).normalize();
        if (disk.startsWith(root) && Files.isRegularFile(disk)) {
            return Files.readAllBytes(disk);
        }
        ClassPathResource resource = new ClassPathResource("static" + path);
        if (resource.exists()) {
            try (InputStream in = resource.getInputStream()) {
                return in.readAllBytes();
            }
        }
        return null;
    }

    private static void notFound(HttpServletResponse res) throws IOException {
        res.setStatus(404);
        res.setContentType("text/plain; charset=UTF-8");
        byte[] body = "Not found".getBytes(StandardCharsets.UTF_8);
        res.setContentLength(body.length);
        res.getOutputStream().write(body);
    }
}
