package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.PlatformManager;
import com.tahelaev.tahelaev.domain.SystemAdmin;
import com.tahelaev.tahelaev.repository.PlatformManagerRepository;
import com.tahelaev.tahelaev.repository.SystemAdminRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.Locale;

@Service
@RequiredArgsConstructor
public class DatabaseUserDetailsService implements UserDetailsService {

    private final PlatformManagerRepository platformManagerRepository;
    private final SystemAdminRepository systemAdminRepository;

    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        PlatformManager platformManager = platformManagerRepository.findByEmailIgnoreCase(normalizedEmail)
                .orElse(null);
        if (platformManager != null) {
            return User.withUsername(platformManager.getEmail())
                    .password(platformManager.getPassword())
                    .roles("PLATFORM_ADMIN")
                    .build();
        }

        SystemAdmin systemAdmin = systemAdminRepository.findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));
        return User.withUsername(systemAdmin.getEmail())
                .password(systemAdmin.getPassword())
                .roles("SYSTEM_ADMIN")
                .build();
    }
}
