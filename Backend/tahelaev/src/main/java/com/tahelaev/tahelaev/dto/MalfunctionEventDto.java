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
public class MalfunctionEventDto {
    private UUID robotId;
    private String robotName;
    private String reason;
    private long tickNumber;
    private LocalDateTime timestamp;
}
