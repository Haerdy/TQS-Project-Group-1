package com.tahelaev.tahelaev.service;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.tahelaev.tahelaev.domain.*;
import com.tahelaev.tahelaev.exception.ConflictException;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.repository.EndUserRepository;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.UserRepository;
import com.tahelaev.tahelaev.dto.UserDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class UserServiceTest {
    private EndUserRepository endUsers;
    private FleetRepository fleets;
    private UserRepository users;
    private PasswordEncoder passwords;
    private UserService service;

    @BeforeEach
    void setUp() {
        endUsers = mock(EndUserRepository.class);
        fleets = mock(FleetRepository.class);
        users = mock(UserRepository.class);
        passwords = mock(PasswordEncoder.class);
        service = new UserService(endUsers, fleets, users, passwords);
    }

    @Test
    @Requirement("TG-8")
    void createEndUserNormalizesValuesHashesPasswordAndAssociatesFleet() {
        UUID fleetId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Fleet fleet = Fleet.builder().id(fleetId).build();
        when(users.findByEmail("person@example.com")).thenReturn(Optional.empty());
        when(fleets.findById(fleetId)).thenReturn(Optional.of(fleet));
        when(passwords.encode("plain")).thenReturn("hash");
        when(endUsers.save(any(EndUser.class))).thenAnswer(invocation -> {
            EndUser saved = invocation.getArgument(0);
            saved.setId(userId);
            return saved;
        });

        UserDto result = service.createEndUser(" Person ", " PERSON@EXAMPLE.COM ", "plain", "Address", fleetId);

        assertEquals(userId, result.getId());
        assertEquals("Person", result.getName());
        assertEquals("person@example.com", result.getEmail());
        assertEquals("END_USER", result.getRole());
        assertEquals(fleetId, result.getFleetId());
        assertEquals("Address", result.getAddress());
        verify(passwords).encode("plain");
    }

    @Test
    @Requirement("TG-8")
    void createEndUserRejectsDuplicateEmailAndMissingFleet() {
        UUID fleetId = UUID.randomUUID();
        when(users.findByEmail("person@example.com")).thenReturn(Optional.of(EndUser.builder().build()));
        assertThrows(ConflictException.class, () -> service.createEndUser("P", "PERSON@EXAMPLE.COM", "p", null, fleetId));
        verifyNoInteractions(fleets, passwords, endUsers);

        when(users.findByEmail("new@example.com")).thenReturn(Optional.empty());
        when(fleets.findById(fleetId)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> service.createEndUser("P", "new@example.com", "p", null, fleetId));
        verifyNoInteractions(passwords, endUsers);
    }

    @Test
    void findsUserOrThrowsAndListsEndUsersByFleet() {
        UUID id = UUID.randomUUID();
        EndUser user = EndUser.builder().id(id).name("P").email("p@x.test").address("A").build();
        when(users.findById(id)).thenReturn(Optional.of(user));
        assertEquals("END_USER", service.getUserById(id).getRole());
        UUID missingId = UUID.randomUUID();
        when(users.findById(missingId)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> service.getUserById(missingId));
        when(endUsers.findByFleetId(id)).thenReturn(List.of(user));
        assertEquals(1, service.getUsersByFleet(id).size());
    }

    @Test
    void mapsAdminUserTypesAndNullableFleetAndAddress() {
        UUID fleetId = UUID.randomUUID();
        SystemAdmin admin = SystemAdmin.builder().id(UUID.randomUUID()).name("Admin").email("a@x.test")
                .fleet(Fleet.builder().id(fleetId).build()).build();
        PlatformManager platform = PlatformManager.builder().id(UUID.randomUUID()).name("Platform").email("p@x.test").build();
        assertEquals("SYSTEM_ADMIN", service.toDto(admin).getRole());
        assertEquals(fleetId, service.toDto(admin).getFleetId());
        assertNull(service.toDto(admin).getAddress());
        assertEquals("PLATFORM_ADMIN", service.toDto(platform).getRole());
        assertNull(service.toDto(platform).getFleetId());
    }
}
