package com.tahelaev.tahelaev.controller;

import com.tahelaev.tahelaev.dto.ErrorResponseDto;
import com.tahelaev.tahelaev.dto.UserDto;
import com.tahelaev.tahelaev.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
@Tag(name = "Users")
public class UserController {

    private final UserService userService;

    @Operation(
            summary = "Register a new end user",
            description = "Public endpoint (US01). Creates a new patient/customer account linked to the specified hospital fleet. If `password` is omitted or blank, a default password (`password123`) is applied.")
    @SecurityRequirements
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "End user created"),
            @ApiResponse(responseCode = "400", description = "Invalid input data",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "404", description = "Target fleet not found",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "409", description = "Email already registered",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @PostMapping("/end-users")
    public ResponseEntity<UserDto> createEndUser(@RequestBody UserDto request) {
        String password = request.getPassword() == null || request.getPassword().isBlank()
                ? "password123"
                : request.getPassword();
        UserDto user = userService.createEndUser(
                request.getName(),
                request.getEmail(),
                password,
                request.getAddress(),
                request.getFleetId()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(user);
    }

    @Operation(
            summary = "Get user by ID",
            description = "Roles: `PLATFORM_ADMIN`, `SYSTEM_ADMIN`, or `END_USER` (own profile only).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "User found"),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Forbidden for another user's record", content = @Content),
            @ApiResponse(responseCode = "404", description = "User not found",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @GetMapping("/{id}")
    public ResponseEntity<UserDto> getUserById(
            @Parameter(description = "User UUID") @PathVariable UUID id) {
        return ResponseEntity.ok(userService.getUserById(id));
    }

    @Operation(
            summary = "List users belonging to a fleet",
            description = "Roles: `PLATFORM_ADMIN` (any fleet) or `SYSTEM_ADMIN` (own fleet only; cross-tenant returns `404`).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "List of fleet users"),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Forbidden for this role", content = @Content),
            @ApiResponse(responseCode = "404", description = "Fleet not found or outside caller tenant",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @GetMapping("/fleet/{fleetId}")
    public ResponseEntity<List<UserDto>> getUsersByFleet(
            @Parameter(description = "Hospital fleet UUID") @PathVariable UUID fleetId) {
        return ResponseEntity.ok(userService.getUsersByFleet(fleetId));
    }
}
