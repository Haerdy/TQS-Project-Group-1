package com.tahelaev.tahelaev.dto;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ParcelPriorityUpdateDto {

    @NotNull(message = "Urgency flag is required")
    private Boolean urgent;
}
