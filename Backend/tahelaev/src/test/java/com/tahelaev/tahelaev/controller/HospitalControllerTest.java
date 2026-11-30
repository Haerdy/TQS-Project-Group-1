package com.tahelaev.tahelaev.controller;

import com.tahelaev.tahelaev.dto.HospitalDto;
import com.tahelaev.tahelaev.dto.HospitalOnboardRequestDto;
import com.tahelaev.tahelaev.service.DuplicateHospitalNameException;
import com.tahelaev.tahelaev.service.DuplicateSystemAdminEmailException;
import com.tahelaev.tahelaev.service.HospitalService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HospitalControllerTest {

    @Mock
    private HospitalService hospitalService;
    @InjectMocks
    private HospitalController hospitalController;

    @Test
    void onboardReturnsCreatedHospital() {
        HospitalOnboardRequestDto request = new HospitalOnboardRequestDto();
        HospitalDto hospital = hospital();
        when(hospitalService.onboard(request)).thenReturn(hospital);

        ResponseEntity<HospitalDto> response = hospitalController.onboard(request);

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        assertEquals(hospital, response.getBody());
        verify(hospitalService).onboard(request);
    }

    @Test
    void listReturnsHospitalsFromService() {
        List<HospitalDto> hospitals = List.of(hospital());
        when(hospitalService.findAll()).thenReturn(hospitals);

        ResponseEntity<List<HospitalDto>> response = hospitalController.list();

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(hospitals, response.getBody());
    }

    @Test
    void duplicateHospitalNameReturnsConflictWithRequiredMessage() {
        DuplicateHospitalNameException exception = new DuplicateHospitalNameException();

        ResponseEntity<Map<String, String>> response =
                hospitalController.handleDuplicateHospitalName(exception);

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals(Map.of("error", "A hospital with this name already exists"), response.getBody());
    }

    @Test
    void duplicateAdminEmailReturnsConflictWithErrorMessage() {
        DuplicateSystemAdminEmailException exception = new DuplicateSystemAdminEmailException();

        ResponseEntity<Map<String, String>> response =
                hospitalController.handleDuplicateSystemAdminEmail(exception);

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals(Map.of("error", "A user with this email already exists"), response.getBody());
    }

    private HospitalDto hospital() {
        return new HospitalDto(UUID.randomUUID(), "Hospital Alfa", "Active", "admin@alfa.test");
    }
}
