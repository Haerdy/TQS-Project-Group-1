package com.tahelaev.tahelaev.dto;

import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.RobotStatus;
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
public class ActiveOrderDto {
    private Long parcelId;
    private String trackingCode;
    private ParcelStatus status;
    private boolean urgent;
    private String pickupAddress;
    private String deliveryAddress;
    private UUID robotId;
    private String robotName;
    private RobotStatus robotStatus;
    private LocalDateTime eta;
    private boolean delayed;
    private LocalDateTime createdAt;
}
