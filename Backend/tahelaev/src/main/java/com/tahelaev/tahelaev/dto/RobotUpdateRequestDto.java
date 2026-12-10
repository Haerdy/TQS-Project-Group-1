package com.tahelaev.tahelaev.dto;

import com.tahelaev.tahelaev.enums.RobotStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RobotUpdateRequestDto {

    private String name;
    private String model;
    private Float maxWeight;
    private Float maxSpeedKm;
    private Double cargoSpaceLiters;

    // Optional temperature bounds for refrigerated robots
    private Float minTempC;
    private Float maxTempC;
    private Float targetTempC;

    // Operational status is read-only; accepted in payload solely to reject manual edits with HTTP 400 (US03)
    private RobotStatus status;
}
