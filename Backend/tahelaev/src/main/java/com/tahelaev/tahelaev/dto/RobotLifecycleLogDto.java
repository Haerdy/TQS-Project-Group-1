package com.tahelaev.tahelaev.dto;

import com.tahelaev.tahelaev.enums.RobotLifecycle;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RobotLifecycleLogDto {
    private UUID id;
    private UUID robotId;
    private RobotLifecycle fromLifecycle;
    private RobotLifecycle toLifecycle;
    private String changedBy;
    private LocalDateTime changedAt;
}
