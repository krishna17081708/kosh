package com.kosh.common;

import org.springframework.http.HttpStatus;

/**
 * Base class for business errors the client is meant to see. Each carries a stable machine-readable
 * code (the frontend switches on it) and the HTTP status. Unexpected exceptions do NOT extend this,
 * so their internal messages never reach the client.
 */
public class ApiException extends RuntimeException {

    private final String code;
    private final HttpStatus status;

    public ApiException(String code, HttpStatus status, String message) {
        super(message);
        this.code = code;
        this.status = status;
    }

    public String getCode() { return code; }
    public HttpStatus getStatus() { return status; }
}
