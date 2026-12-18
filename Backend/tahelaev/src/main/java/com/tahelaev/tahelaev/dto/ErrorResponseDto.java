package com.tahelaev.tahelaev.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Schema(description = "Standard error payload returned by the API exception handler")
public class ErrorResponseDto {
    @Schema(description = "HTTP status code", example = "400")
    private int status;
    @Schema(description = "Human-readable error message", example = "Payload capacity must be greater than 0")
    private String message;
    @Schema(description = "Server timestamp when the error occurred")
    private LocalDateTime timestamp;
}
