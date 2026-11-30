package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.Hospital;
import com.tahelaev.tahelaev.domain.SystemAdmin;
import com.tahelaev.tahelaev.dto.HospitalDto;
import com.tahelaev.tahelaev.dto.HospitalOnboardRequestDto;
import com.tahelaev.tahelaev.repository.HospitalRepository;
import com.tahelaev.tahelaev.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HospitalServiceTest {

    @Mock
    private HospitalRepository hospitalRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @InjectMocks
    private HospitalService hospitalService;

    @Test
    void onboardCreatesHospitalAndSystemAdminTogether() {
        HospitalOnboardRequestDto request = request(" Hospital Alfa ", " ADMIN@ALFA.TEST ");
        when(hospitalRepository.existsByNormalizedName("hospital alfa")).thenReturn(false);
        when(userRepository.existsByEmailIgnoreCase("admin@alfa.test")).thenReturn(false);
        when(passwordEncoder.encode("secret")).thenReturn("hashed-secret");
        when(hospitalRepository.saveAndFlush(any(Hospital.class))).thenAnswer(invocation -> {
            Hospital hospital = invocation.getArgument(0);
            hospital.setId(UUID.randomUUID());
            return hospital;
        });

        HospitalDto result = hospitalService.onboard(request);

        ArgumentCaptor<Hospital> hospitalCaptor = ArgumentCaptor.forClass(Hospital.class);
        verify(hospitalRepository).saveAndFlush(hospitalCaptor.capture());
        Hospital savedHospital = hospitalCaptor.getValue();
        SystemAdmin savedAdmin = savedHospital.getSystemAdmin();
        assertEquals("Hospital Alfa", result.name());
        assertEquals("Active", result.status());
        assertEquals("admin@alfa.test", result.systemAdminEmail());
        assertEquals("hospital alfa", savedHospital.getNormalizedName());
        assertEquals(savedHospital, savedAdmin.getHospital());
        assertEquals("admin@alfa.test", savedAdmin.getEmail());
        assertEquals("hashed-secret", savedAdmin.getPassword());
    }

    @Test
    void onboardRejectsCaseInsensitiveDuplicateHospitalNameBeforeCreatingAdmin() {
        when(hospitalRepository.existsByNormalizedName("hospital alfa")).thenReturn(true);

        DuplicateHospitalNameException exception = assertThrows(
                DuplicateHospitalNameException.class,
                () -> hospitalService.onboard(request("hospital alfa", "admin@alfa.test")));

        assertEquals("A hospital with this name already exists", exception.getMessage());
        verify(userRepository, never()).existsByEmailIgnoreCase(any());
        verify(passwordEncoder, never()).encode(any());
        verify(hospitalRepository, never()).saveAndFlush(any());
    }

    @Test
    void onboardRejectsDuplicateSystemAdminEmailWithoutSavingHospital() {
        when(hospitalRepository.existsByNormalizedName("hospital alfa")).thenReturn(false);
        when(passwordEncoder.encode("secret")).thenReturn("hashed-secret");
        when(userRepository.existsByEmailIgnoreCase("admin@alfa.test")).thenReturn(true);

        DuplicateSystemAdminEmailException exception = assertThrows(
                DuplicateSystemAdminEmailException.class,
                () -> hospitalService.onboard(request("Hospital Alfa", "admin@alfa.test")));

        assertEquals("A user with this email already exists", exception.getMessage());
        verify(hospitalRepository, never()).saveAndFlush(any());
    }

    @Test
    void findAllMapsHospitalsToDtos() {
        Hospital hospital = hospital("Hospital Alfa", "admin@alfa.test");
        when(hospitalRepository.findAll()).thenReturn(List.of(hospital));

        List<HospitalDto> hospitals = hospitalService.findAll();

        assertEquals(1, hospitals.size());
        assertEquals("Hospital Alfa", hospitals.get(0).name());
        assertEquals("Active", hospitals.get(0).status());
        assertEquals("admin@alfa.test", hospitals.get(0).systemAdminEmail());
    }

    @Test
    void findAllReturnsEmptyListWhenNoHospitalsExist() {
        when(hospitalRepository.findAll()).thenReturn(List.of());

        assertEquals(List.of(), hospitalService.findAll());
    }

    private HospitalOnboardRequestDto request(String hospitalName, String adminEmail) {
        HospitalOnboardRequestDto request = new HospitalOnboardRequestDto();
        request.setHospitalName(hospitalName);
        request.setSystemAdminEmail(adminEmail);
        request.setSystemAdminName("Hospital Admin");
        request.setSystemAdminPassword("secret");
        return request;
    }

    private Hospital hospital(String name, String email) {
        SystemAdmin admin = SystemAdmin.builder()
                .name("Hospital Admin")
                .email(email)
                .password("hashed-secret")
                .build();
        Hospital hospital = Hospital.builder()
                .id(UUID.randomUUID())
                .name(name)
                .normalizedName(name.toLowerCase())
                .systemAdmin(admin)
                .build();
        admin.setHospital(hospital);
        return hospital;
    }
}
