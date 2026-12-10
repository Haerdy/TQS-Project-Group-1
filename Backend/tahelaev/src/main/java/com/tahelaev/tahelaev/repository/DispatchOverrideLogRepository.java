package com.tahelaev.tahelaev.repository;

import com.tahelaev.tahelaev.domain.DispatchOverrideLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface DispatchOverrideLogRepository extends JpaRepository<DispatchOverrideLog, UUID> {
    List<DispatchOverrideLog> findByParcelIdOrderByCreatedAtDesc(Long parcelId);
}
