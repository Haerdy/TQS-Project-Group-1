package com.tahelaev.tahelaev.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class HospitalOnboardRequestDto {

    @NotBlank
    private String hospitalName;

    @NotBlank
    @Email
    private String systemAdminEmail;

    @NotBlank
    private String systemAdminName;

    @NotBlank
    private String systemAdminPassword;
}
