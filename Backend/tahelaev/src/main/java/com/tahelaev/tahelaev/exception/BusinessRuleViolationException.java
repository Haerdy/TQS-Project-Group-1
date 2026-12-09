package com.tahelaev.tahelaev.exception;

/**
 * Thrown when an operation violates a dispatch or order business rule (e.g., BR1-BR4, BR12).
 */
public class BusinessRuleViolationException extends RuntimeException {
    public BusinessRuleViolationException(String message) {
        super(message);
    }
}
