package com.tahelaev.tahelaev.exception;

/**
 * Thrown when an order cannot move to the requested status from the one it is in (e.g., BR5), answered with 409.
 */
public class InvalidStateException extends RuntimeException {
    public InvalidStateException(String message) {
        super(message);
    }
}
