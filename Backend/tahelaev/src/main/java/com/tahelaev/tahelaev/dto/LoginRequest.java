package com.tahelaev.tahelaev.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

@Schema(description = "Credentials for session login")
public record LoginRequest(
        @Schema(description = "Registered account email", example = "sysadmin@email.com")
        @NotBlank @Email String email,
        @Schema(description = "Account password", example = "password", format = "password")
        @NotBlank String password) { }
