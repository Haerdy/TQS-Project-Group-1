package com.tahelaev.tahelaev.controller;

import com.tahelaev.tahelaev.auth.AuthenticatedUser;
import com.tahelaev.tahelaev.dto.LoginRequest;
import com.tahelaev.tahelaev.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {
    private final AuthService authService;

    @PostMapping("/login")
    public ResponseEntity<AuthenticatedUser> login(@Valid @RequestBody LoginRequest request,
                                                    HttpServletRequest httpRequest) {
        HttpSession existing = httpRequest.getSession(false);
        if (existing != null) existing.invalidate();
        return ResponseEntity.ok(authService.login(request.email(), request.password(), httpRequest.getSession(true)));
    }

    @GetMapping("/me")
    public ResponseEntity<AuthenticatedUser> me(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        AuthenticatedUser user = session == null ? null
                : (AuthenticatedUser) session.getAttribute(AuthenticatedUser.SESSION_ATTRIBUTE);
        if (user == null) return ResponseEntity.status(401).build();
        return ResponseEntity.ok(user);
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) session.invalidate();
        return ResponseEntity.noContent().build();
    }
}
