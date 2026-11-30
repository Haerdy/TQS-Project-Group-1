package com.tahelaev.tahelaev.service;

public class DuplicateHospitalNameException extends RuntimeException {
    public DuplicateHospitalNameException() {
        super("A hospital with this name already exists");
    }
}
