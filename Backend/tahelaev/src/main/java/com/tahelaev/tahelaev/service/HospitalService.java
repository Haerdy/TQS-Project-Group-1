package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.Hospital;
import com.tahelaev.tahelaev.domain.SystemAdmin;
import com.tahelaev.tahelaev.dto.HospitalDto;
import com.tahelaev.tahelaev.dto.HospitalOnboardRequestDto;
import com.tahelaev.tahelaev.repository.HospitalRepository;
import com.tahelaev.tahelaev.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class HospitalService {

    private final HospitalRepository hospitalRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Transactional
    public HospitalDto onboard(HospitalOnboardRequestDto request) {
        String normalizedName = request.getHospitalName().trim();
        String uniqueName = normalizedName.toLowerCase(Locale.ROOT);
        if (hospitalRepository.existsByNormalizedName(uniqueName)) {
            throw new DuplicateHospitalNameException();
        }

        SystemAdmin admin = SystemAdmin.builder()
                .name(request.getSystemAdminName().trim())
                .email(request.getSystemAdminEmail().trim().toLowerCase(Locale.ROOT))
                .password(passwordEncoder.encode(request.getSystemAdminPassword()))
                .build();
        if (userRepository.existsByEmailIgnoreCase(admin.getEmail())) {
            throw new DuplicateSystemAdminEmailException();
        }

        Hospital hospital = Hospital.builder()
                .name(normalizedName)
                .normalizedName(uniqueName)
                .systemAdmin(admin)
                .build();
        admin.setHospital(hospital);
        Hospital savedHospital = hospitalRepository.saveAndFlush(hospital);
        return toDto(savedHospital);
    }

    @Transactional(readOnly = true)
    public List<HospitalDto> findAll() {
        return hospitalRepository.findAll().stream().map(this::toDto).toList();
    }

    private HospitalDto toDto(Hospital hospital) {
        return new HospitalDto(
                hospital.getId(),
                hospital.getName(),
                toDisplayStatus(hospital.getStatus().name()),
                hospital.getSystemAdmin().getEmail());
    }

    private String toDisplayStatus(String status) {
        return status.substring(0, 1) + status.substring(1).toLowerCase(Locale.ROOT);
    }
}
