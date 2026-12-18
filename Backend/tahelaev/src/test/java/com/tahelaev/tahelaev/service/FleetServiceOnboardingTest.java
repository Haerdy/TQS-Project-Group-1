package com.tahelaev.tahelaev.service;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.dto.FleetCreateRequestDto;
import com.tahelaev.tahelaev.exception.ConflictException;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.InstancePricePolicyRepository;
import com.tahelaev.tahelaev.repository.PlatformManagerRepository;
import com.tahelaev.tahelaev.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.mockito.ArgumentCaptor;

class FleetServiceOnboardingTest {
    private FleetRepository fleets;
    private UserRepository users;
    private FleetService service;

    @BeforeEach
    void setUp() {
        fleets = mock(FleetRepository.class);
        users = mock(UserRepository.class);
        service = new FleetService(fleets, mock(PlatformManagerRepository.class),
                mock(InstancePricePolicyRepository.class), new BCryptPasswordEncoder(), users);
    }

    @Test
    @Requirement("TG-8")
    void createsEmptyTenantAndHashedSystemAdminCredentials() {
        when(fleets.existsByFleetNameIgnoreCase("Hospital Alfa")).thenReturn(false);
        when(users.findByEmail("admin@alfa.test")).thenReturn(Optional.empty());
        when(fleets.save(any(Fleet.class))).thenAnswer(call -> call.getArgument(0));

        var result = service.createFleet(FleetCreateRequestDto.builder().fleetName(" Hospital Alfa ")
                .pickupAddress(" Farmácia Alfa ").pickupLatitude(40.634).pickupLongitude(-8.656).systemAdminName("Alfa Admin").systemAdminEmail("ADMIN@ALFA.TEST")
                .systemAdminPassword("secret").build());

        ArgumentCaptor<Fleet> saved = ArgumentCaptor.forClass(Fleet.class);
        verify(fleets).save(saved.capture());
        assertEquals("Hospital Alfa", result.getFleetName());
        assertEquals("admin@alfa.test", result.getSystemAdminEmail());
        assertEquals("Farmácia Alfa", saved.getValue().getPickupAddress());
        assertEquals("Farmácia Alfa", result.getPickupAddress());
        assertEquals(40.634, result.getPickupLatitude());
        assertEquals(-8.656, result.getPickupLongitude());
        assertTrue(new BCryptPasswordEncoder().matches("secret", saved.getValue().getSystemAdmin().getPassword()));
        assertTrue(saved.getValue().getRobots().isEmpty());
        assertTrue(saved.getValue().getParcels().isEmpty());
    }

    @Test
    @Requirement("TG-8")
    void rejectsHospitalNameIgnoringCaseBeforeCreatingAnyRecords() {
        when(fleets.existsByFleetNameIgnoreCase("hospital alfa")).thenReturn(true);
        FleetCreateRequestDto request = FleetCreateRequestDto.builder().fleetName("hospital alfa").pickupAddress("Farmácia Alfa")
                .systemAdminName("Admin").systemAdminEmail("admin@alfa.test").systemAdminPassword("secret").build();
        ConflictException error = assertThrows(ConflictException.class, () -> service.createFleet(request));
        assertEquals("A hospital with this name already exists", error.getMessage());
        verify(fleets, never()).save(any(Fleet.class));
    }
}
