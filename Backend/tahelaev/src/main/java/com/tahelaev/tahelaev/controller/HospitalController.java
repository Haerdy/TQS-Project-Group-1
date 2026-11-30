package com.tahelaev.tahelaev.controller;

import com.tahelaev.tahelaev.dto.HospitalDto;
import com.tahelaev.tahelaev.dto.HospitalOnboardRequestDto;
import com.tahelaev.tahelaev.service.DuplicateHospitalNameException;
import com.tahelaev.tahelaev.service.DuplicateSystemAdminEmailException;
import com.tahelaev.tahelaev.service.HospitalService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/platform/hospitals")
@RequiredArgsConstructor
public class HospitalController {

    private final HospitalService hospitalService;

    @PostMapping
    public ResponseEntity<HospitalDto> onboard(@Valid @RequestBody HospitalOnboardRequestDto request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(hospitalService.onboard(request));
    }

    @GetMapping
    public ResponseEntity<List<HospitalDto>> list() {
        return ResponseEntity.ok(hospitalService.findAll());
    }

    @ExceptionHandler(DuplicateHospitalNameException.class)
    public ResponseEntity<Map<String, String>> handleDuplicateHospitalName(
            DuplicateHospitalNameException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", exception.getMessage()));
    }

    @ExceptionHandler(DuplicateSystemAdminEmailException.class)
    public ResponseEntity<Map<String, String>> handleDuplicateSystemAdminEmail(
            DuplicateSystemAdminEmailException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", exception.getMessage()));
    }
}
