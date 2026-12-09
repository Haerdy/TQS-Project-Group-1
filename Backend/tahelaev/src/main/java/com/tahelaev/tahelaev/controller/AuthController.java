package com.tahelaev.tahelaev.controller;

import com.tahelaev.tahelaev.dto.LoginRequestDto;
import com.tahelaev.tahelaev.dto.UserDto;
import com.tahelaev.tahelaev.service.AuthService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {
    private final AuthService authService;

    @PostMapping("/login")
    public ResponseEntity<UserDto> login(@Valid @RequestBody LoginRequestDto request, HttpSession session) {
        return ResponseEntity.ok(authService.login(request.getEmail(), request.getPassword(), session));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpSession session) {
        authService.logout(session);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/support/{fleetId}")
    public ResponseEntity<Void> support(@PathVariable UUID fleetId, HttpSession session) {
        authService.openSupportMode(fleetId, session);
        return ResponseEntity.noContent().build();
    }
}
