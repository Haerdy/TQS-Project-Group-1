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
public class RobotRecallRequestDto {
    @NotNull(message = "Recall confirmation is required")
    private Boolean confirmed;

    private String reason;
}
