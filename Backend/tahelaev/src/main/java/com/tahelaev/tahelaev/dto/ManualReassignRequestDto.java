package com.tahelaev.tahelaev.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ManualReassignRequestDto {

    @NotNull(message = "New robot ID is required")
    private UUID newRobotId;

    @NotBlank(message = "Reassignment note is required")
    private String note;

    private UUID systemAdminId;
}
