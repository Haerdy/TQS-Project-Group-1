package com.tahelaev.tahelaev.exception;

/**
 * Thrown when a caller's role is not authorized to perform the requested operation (BR10).
 */
public class ForbiddenOperationException extends RuntimeException {
    public ForbiddenOperationException(String message) {
        super(message);
    }
}
