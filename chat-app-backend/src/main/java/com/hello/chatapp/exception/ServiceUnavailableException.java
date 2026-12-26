package com.hello.chatapp.exception;

/**
 * Something the request needs is temporarily unavailable, so the caller may retry. Mapped to HTTP 503.
 */
public class ServiceUnavailableException extends RuntimeException {
    public ServiceUnavailableException(String message) {
        super(message);
    }
}
