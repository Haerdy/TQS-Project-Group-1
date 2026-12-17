package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.User;
import com.tahelaev.tahelaev.dto.UserDto;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.tahelaev.tahelaev.domain.EndUser;
import com.tahelaev.tahelaev.exception.ConflictException;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.repository.EndUserRepository;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserService {
    private final EndUserRepository endUserRepository;
    private final FleetRepository fleetRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Transactional
    public UserDto createEndUser(String name, String email, String password, String address, UUID fleetId) {
        String normalizedEmail = email.trim().toLowerCase(java.util.Locale.ROOT);
        if (userRepository.findByEmail(normalizedEmail).isPresent()) throw new ConflictException("Email already exists");
        var fleet = fleetRepository.findById(fleetId).orElseThrow(() -> new ResourceNotFoundException("Hospital not found"));
        return toDto(endUserRepository.save(EndUser.builder().name(name.trim()).email(normalizedEmail)
                .password(passwordEncoder.encode(password)).address(address).fleet(fleet).build()));
    }

    public UserDto getUserById(UUID id) {
        return toDto(userRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("User not found")));
    }

    public List<UserDto> getUsersByFleet(UUID fleetId) {
        return endUserRepository.findByFleetId(fleetId).stream().map(this::toDto).toList();
    }

    public UserDto toDto(User user) {
        String role = user instanceof EndUser ? "END_USER" : user instanceof com.tahelaev.tahelaev.domain.SystemAdmin ? "SYSTEM_ADMIN" : "PLATFORM_ADMIN";
        UUID fleetId = user instanceof EndUser u && u.getFleet() != null ? u.getFleet().getId()
                : user instanceof com.tahelaev.tahelaev.domain.SystemAdmin u && u.getFleet() != null ? u.getFleet().getId() : null;
        String address = user instanceof EndUser u ? u.getAddress() : null;
        return UserDto.builder().id(user.getId()).name(user.getName()).email(user.getEmail()).role(role)
                .fleetId(fleetId).address(address).build();
    }
}
