package com.bizpos.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.Map;

/** JSON error writer used by servlet filters (errors there bypass @RestControllerAdvice). */
public final class FilterErrors {

    private FilterErrors() {
    }

    public static void write(HttpServletResponse res, ObjectMapper mapper, int status, String message, String code)
            throws IOException {
        res.setStatus(status);
        res.setContentType("application/json");
        mapper.writeValue(res.getWriter(), Map.of("error", Map.of("message", message, "code", code)));
    }
}
