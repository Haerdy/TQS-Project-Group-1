package com.tahelaev.tahelaev.service;

public class DuplicateSystemAdminEmailException extends RuntimeException {
    public DuplicateSystemAdminEmailException() {
        super("A user with this email already exists");
    }
}
