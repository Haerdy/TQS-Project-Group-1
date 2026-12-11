package com.tahelaev.tahelaev.exception;

/**
 * Thrown when a requested entity does not exist or belongs to another hospital tenant (BR10).
 */
public class ResourceNotFoundException extends RuntimeException {
    public ResourceNotFoundException(String message) {
        super(message);
    }
}
