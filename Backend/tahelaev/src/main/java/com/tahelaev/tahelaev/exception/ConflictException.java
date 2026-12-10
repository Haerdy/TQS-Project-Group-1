package com.tahelaev.tahelaev.exception;

/**
 * Thrown when an operation conflicts with the current state of a resource (e.g., invalid lifecycle transition or deleting an active robot).
 */
public class ConflictException extends RuntimeException {
    public ConflictException(String message) {
        super(message);
    }
}
