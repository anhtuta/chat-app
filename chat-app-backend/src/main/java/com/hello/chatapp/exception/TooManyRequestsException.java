package com.hello.chatapp.exception;

/**
 * The caller went over a request rate limit. Mapped to HTTP 429.
 */
public class TooManyRequestsException extends RuntimeException {
    public TooManyRequestsException(String message) {
        super(message);
    }
}
