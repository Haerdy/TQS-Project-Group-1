package com.tahelaev.tahelaev.dto;

import java.util.UUID;

public record HospitalDto(UUID id, String name, String status, String systemAdminEmail) {
}
