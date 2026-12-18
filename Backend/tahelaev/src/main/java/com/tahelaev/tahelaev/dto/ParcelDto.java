package com.tahelaev.tahelaev.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ParcelDto {
    private Long id;
    private String trackingCode;
    private String pickupCode;
    private Size size;
    private float weight;
    private boolean needsRefrigeration;
    private Float storageTemperature;
    private String deliveryAddress;
    private ParcelStatus status;
    private String statusMessage;
    private LocalDateTime createdAt;
    private LocalDateTime pickupDeadline;
    private LocalDateTime eta;
    private String pickupAddress;
    @JsonProperty("isUrgent")
    private boolean isUrgent;
    private String failureReason;
    private DeliveryCostDto deliveryCost;
    private PaymentDto payment;
    private UUID endUserId;
    private UUID robotId;
    private UUID fleetId;
    private List<ItemDto> items;
    private List<ParcelStatusChangeDto> statusHistory;
}
