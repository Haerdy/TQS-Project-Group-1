package com.tahelaev.tahelaev.repository;

import com.tahelaev.tahelaev.domain.RobotLifecycleLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface RobotLifecycleLogRepository extends JpaRepository<RobotLifecycleLog, UUID> {
    List<RobotLifecycleLog> findByRobotIdOrderByChangedAtDesc(UUID robotId);
}
