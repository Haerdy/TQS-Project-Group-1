package com.tahelaev.tahelaev.repository;

import com.tahelaev.tahelaev.domain.Hospital;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface HospitalRepository extends JpaRepository<Hospital, UUID> {
    boolean existsByNormalizedName(String normalizedName);
}
