package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.auth.AuthenticatedUser;
import com.tahelaev.tahelaev.domain.EndUser;
import com.tahelaev.tahelaev.domain.PlatformManager;
import com.tahelaev.tahelaev.domain.SystemAdmin;
import com.tahelaev.tahelaev.domain.User;
import com.tahelaev.tahelaev.repository.UserRepository;
import com.tahelaev.tahelaev.exception.InvalidCredentialsException;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuthService {
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Transactional(readOnly = true)
    public AuthenticatedUser login(String email, String password, HttpSession session) {
        User user = userRepository.findByEmail(email.trim().toLowerCase())
                .filter(candidate -> passwordEncoder.matches(password, candidate.getPassword()))
                .orElseThrow(InvalidCredentialsException::new);
        AuthenticatedUser principal = toPrincipal(user);
        session.setAttribute(AuthenticatedUser.SESSION_ATTRIBUTE, principal);
        return principal;
    }

    private AuthenticatedUser toPrincipal(User user) {
        String role;
        java.util.UUID fleetId = null;
        String address = null;
        String pickupAddress = null;
        String fleetName = null;
        if (user instanceof EndUser endUser) {
            role = "END_USER";
            fleetId = endUser.getFleet() == null ? null : endUser.getFleet().getId();
            address = endUser.getAddress();
            pickupAddress = endUser.getFleet() == null ? null : endUser.getFleet().effectivePickupAddress();
            fleetName = endUser.getFleet() == null ? null : endUser.getFleet().getFleetName();
        } else if (user instanceof SystemAdmin admin) {
            role = "SYSTEM_ADMIN";
            fleetId = admin.getFleet() == null ? null : admin.getFleet().getId();
            fleetName = admin.getFleet() == null ? null : admin.getFleet().getFleetName();
        } else if (user instanceof PlatformManager) {
            role = "PLATFORM_ADMIN";
        } else {
            throw new IllegalArgumentException("Unsupported user type");
        }
        return new AuthenticatedUser(user.getId(), user.getName(), user.getEmail(), role, fleetId, address, pickupAddress, fleetName);
    }
}
