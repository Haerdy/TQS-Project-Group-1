package com.tahelaev.tahelaev.dto;

import com.tahelaev.tahelaev.enums.ParcelStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RobotRecallResponseDto {
    private RobotDto robot;
    private Long affectedParcelId;
    private String affectedParcelTrackingCode;
    private ParcelStatus affectedParcelStatus;
    private String failureReason;
    private String orderOutcome;
}
