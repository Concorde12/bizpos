package com.bizpos.exception;

import com.bizpos.util.ApiException;
import com.bizpos.util.Maps;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Turns every error into { "error": { "message", "code", "details?" } }.
 * Stack traces and database internals are never sent to the client.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private static ResponseEntity<Map<String, Object>> body(int status, String message, String code, Object details) {
        Map<String, Object> error = new LinkedHashMap<>();
        error.put("message", message);
        error.put("code", code);
        if (details != null) error.put("details", details);
        return ResponseEntity.status(status).body(Map.of("error", error));
    }

    private static String toSnake(String field) {
        if (field == null) return "";
        return field.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toLowerCase();
    }

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<Map<String, Object>> handleApi(ApiException ex) {
        return body(ex.getStatus(), ex.getMessage(), ex.getCode(), ex.getDetails());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidation(MethodArgumentNotValidException ex) {
        List<Map<String, Object>> details = new ArrayList<>();
        ex.getBindingResult().getFieldErrors().forEach(fe ->
                details.add(Maps.of("field", toSnake(fe.getField()), "message", fe.getDefaultMessage())));
        if (details.isEmpty()) {
            ex.getBindingResult().getGlobalErrors().forEach(ge ->
                    details.add(Maps.of("field", "", "message", ge.getDefaultMessage())));
        }
        String message = details.isEmpty() ? "Validation failed." : String.valueOf(details.get(0).get("message"));
        return body(422, message, "VALIDATION_ERROR", details);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, Object>> handleUnreadable(HttpMessageNotReadableException ex) {
        return body(400, "Request body is not valid JSON.", "INVALID_JSON", null);
    }

    @ExceptionHandler({MethodArgumentTypeMismatchException.class, MissingServletRequestParameterException.class})
    public ResponseEntity<Map<String, Object>> handleBadInput(Exception ex) {
        return body(400, "Some input has an invalid format.", "INVALID_INPUT", null);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<Map<String, Object>> handleMediaType(HttpMediaTypeNotSupportedException ex) {
        return body(415, "Send the request body as JSON.", "UNSUPPORTED_MEDIA_TYPE", null);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<Map<String, Object>> handleMethod(HttpRequestMethodNotSupportedException ex) {
        return body(405, "This action is not allowed on this address.", "METHOD_NOT_ALLOWED", null);
    }

    @ExceptionHandler({NoResourceFoundException.class, NoHandlerFoundException.class})
    public ResponseEntity<Map<String, Object>> handleNotFound(Exception ex) {
        return body(404, "API route not found.", "NOT_FOUND", null);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, Object>> handleIntegrity(DataIntegrityViolationException ex) {
        String state = null;
        Throwable cause = ex.getMostSpecificCause();
        if (cause instanceof SQLException sql) state = sql.getSQLState();

        if ("23505".equals(state)) {
            return body(409, "A record with the same unique value already exists.", "DUPLICATE", null);
        }
        if ("23503".equals(state)) {
            return body(409, "This record is linked to other records and cannot be changed that way.", "FK_CONFLICT", null);
        }
        if ("23514".equals(state)) {
            return body(400, "The data breaks a database rule.", "CHECK_VIOLATION", null);
        }
        log.error("Database integrity error: {}", ex.getMostSpecificCause().getMessage());
        return body(500, "A database error occurred.", "DB_ERROR", null);
    }

    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<Map<String, Object>> handleDataAccess(DataAccessException ex) {
        log.error("Database access error: {}", ex.getMostSpecificCause().getMessage());
        return body(500, "A database error occurred.", "DB_ERROR", null);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleUnexpected(Exception ex) {
        log.error("Unexpected error", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of("error", Maps.of("message", "Unexpected server error.", "code", "INTERNAL_ERROR")));
    }
}
