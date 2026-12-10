package com.tahelaev.tahelaev.dto;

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
public class DispatchOverrideLogDto {
    private UUID id;
    private Long parcelId;
    private UUID previousRobotId;
    private UUID newRobotId;
    private UUID performedById;
    private String performedByName;
    private String note;
    private LocalDateTime createdAt;
}
