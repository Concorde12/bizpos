package com.bizpos.util;

/**
 * An error with an HTTP status, a machine code, and a safe user-facing message.
 */
public class ApiException extends RuntimeException {

    private final int status;
    private final String code;
    private final Object details;

    public ApiException(int status, String message, String code) {
        this(status, message, code, null);
    }

    public ApiException(int status, String message, String code, Object details) {
        super(message);
        this.status = status;
        this.code = code;
        this.details = details;
    }

    public int getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }

    public Object getDetails() {
        return details;
    }
}
