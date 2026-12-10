package com.tahelaev.tahelaev.dto;

import com.tahelaev.tahelaev.enums.ParcelStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ParcelStatusChangeDto {
    private ParcelStatus status;
    private LocalDateTime changedAt;
}
