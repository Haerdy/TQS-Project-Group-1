package com.tahelaev.tahelaev.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UserDto {
    private UUID id;
    private String name;
    private String email;
    private String role;
    private UUID fleetId;
    private String address;
    /** Plain-text password used only on sign-up (POST /api/users/end-users); never populated on reads. */
    private String password;
}
