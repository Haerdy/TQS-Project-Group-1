package com.tahelaev.tahelaev.service;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.tahelaev.tahelaev.auth.AuthenticatedUser;
import com.tahelaev.tahelaev.domain.*;
import com.tahelaev.tahelaev.exception.InvalidCredentialsException;
import com.tahelaev.tahelaev.repository.UserRepository;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuthServiceTest {
    private UserRepository users;
    private PasswordEncoder passwords;
    private AuthService service;
    private HttpSession session;

    @BeforeEach
    void setUp() {
        users = mock(UserRepository.class);
        passwords = mock(PasswordEncoder.class);
        session = mock(HttpSession.class);
        service = new AuthService(users, passwords);
    }

    @Test
    @Requirement("TG-9")
    void loginNormalizesEmailStoresEndUserPrincipalAndFleet() {
        UUID userId = UUID.randomUUID();
        UUID fleetId = UUID.randomUUID();
        EndUser user = EndUser.builder().id(userId).name("Customer").email("customer@example.com")
                .password("encoded").fleet(Fleet.builder().id(fleetId).fleetName("Hospital Alfa").pickupAddress("Farmácia Alfa").build()).build();
        when(users.findByEmail("customer@example.com")).thenReturn(Optional.of(user));
        when(passwords.matches("secret", "encoded")).thenReturn(true);

        AuthenticatedUser result = service.login(" CUSTOMER@example.com ", "secret", session);

        assertEquals(new AuthenticatedUser(userId, "Customer", "customer@example.com", "END_USER", fleetId,
                null, "Farmácia Alfa", "Hospital Alfa"), result);
        verify(session).setAttribute(AuthenticatedUser.SESSION_ATTRIBUTE, result);
    }

    @Test
    @Requirement("TG-9")
    void loginSupportsUnassignedEndUserAndSystemAdmin() {
        EndUser endUser = EndUser.builder().id(UUID.randomUUID()).name("Customer").email("c@x.test").password("p").build();
        SystemAdmin admin = SystemAdmin.builder().id(UUID.randomUUID()).name("Admin").email("a@x.test").password("p").build();
        when(users.findByEmail("c@x.test")).thenReturn(Optional.of(endUser));
        when(users.findByEmail("a@x.test")).thenReturn(Optional.of(admin));
        when(passwords.matches(anyString(), eq("p"))).thenReturn(true);

        assertEquals("END_USER", service.login("c@x.test", "pw", session).role());
        assertNull(service.login("c@x.test", "pw", session).fleetId());
        assertEquals("SYSTEM_ADMIN", service.login("a@x.test", "pw", session).role());
        assertNull(service.login("a@x.test", "pw", session).fleetId());
    }

    @Test
    @Requirement("TG-9")
    void loginReturnsHospitalNameOfSystemAdminFleet() {
        UUID fleetId = UUID.randomUUID();
        SystemAdmin admin = SystemAdmin.builder().id(UUID.randomUUID()).name("Admin").email("new-admin@x.test").password("p")
                .fleet(Fleet.builder().id(fleetId).fleetName("Hospital Created Via US01").build()).build();
        when(users.findByEmail("new-admin@x.test")).thenReturn(Optional.of(admin));
        when(passwords.matches("pw", "p")).thenReturn(true);

        AuthenticatedUser result = service.login("new-admin@x.test", "pw", session);

        assertEquals(fleetId, result.fleetId());
        assertEquals("Hospital Created Via US01", result.fleetName());
    }

    @Test
    @Requirement("TG-9")
    void loginSupportsPlatformManager() {
        PlatformManager user = PlatformManager.builder().id(UUID.randomUUID()).name("Platform").email("p@x.test").password("encoded").build();
        when(users.findByEmail("p@x.test")).thenReturn(Optional.of(user));
        when(passwords.matches("pw", "encoded")).thenReturn(true);

        AuthenticatedUser result = service.login("p@x.test", "pw", session);

        assertEquals("PLATFORM_ADMIN", result.role());
        assertNull(result.fleetId());
        assertNull(result.fleetName());
    }

    @Test
    @Requirement("TG-9")
    void missingUserAndWrongPasswordHaveSameFailureAndDoNotCreateSessionIdentity() {
        when(users.findByEmail("missing@x.test")).thenReturn(Optional.empty());
        when(users.findByEmail("known@x.test")).thenReturn(Optional.of(
                EndUser.builder().id(UUID.randomUUID()).name("Known").email("known@x.test").password("encoded").build()));
        when(passwords.matches("wrong", "encoded")).thenReturn(false);

        assertThrows(InvalidCredentialsException.class, () -> service.login("missing@x.test", "x", session));
        assertThrows(InvalidCredentialsException.class, () -> service.login("known@x.test", "wrong", session));
        verify(session, never()).setAttribute(anyString(), any());
    }

    @Test
    void unsupportedUserSubtypeFailsExplicitly() {
        User user = new User(UUID.randomUUID(), "Other", "other@x.test", "encoded") { };
        when(users.findByEmail("other@x.test")).thenReturn(Optional.of(user));
        when(passwords.matches("pw", "encoded")).thenReturn(true);

        assertThrows(IllegalArgumentException.class, () -> service.login("other@x.test", "pw", session));
    }
}
