package com.tahelaev.tahelaev.controller;

import com.tahelaev.tahelaev.dto.ErrorResponseDto;
import com.tahelaev.tahelaev.dto.FleetCreateRequestDto;
import com.tahelaev.tahelaev.dto.FleetDto;
import com.tahelaev.tahelaev.dto.InstancePricePolicyDto;
import com.tahelaev.tahelaev.service.FleetService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/fleets")
@RequiredArgsConstructor
@Tag(name = "Fleets")
public class FleetController {

    private final FleetService fleetService;

    @Operation(
            summary = "Onboard a new hospital fleet",
            description = "Role: `PLATFORM_ADMIN`. Creates a new hospital fleet instance together with its initial `SYSTEM_ADMIN` account and default pricing policy.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Fleet created"),
            @ApiResponse(responseCode = "400", description = "Validation error",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Only Platform Admins can onboard fleets", content = @Content),
            @ApiResponse(responseCode = "409", description = "Fleet name or admin email already exists",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @PostMapping
    public ResponseEntity<FleetDto> createFleet(@Valid @RequestBody FleetCreateRequestDto request) {
        FleetDto fleet = fleetService.createFleet(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(fleet);
    }

    @Operation(
            summary = "List all hospital fleets",
            description = "Role: `PLATFORM_ADMIN`. Returns all onboarded fleets.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "List of fleets"),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Only Platform Admins can list all fleets", content = @Content)
    })
    @GetMapping
    public ResponseEntity<List<FleetDto>> getAllFleets() {
        return ResponseEntity.ok(fleetService.getAllFleets());
    }

    @Operation(
            summary = "Get fleet details by ID",
            description = "Roles: `PLATFORM_ADMIN` (any fleet) or `SYSTEM_ADMIN` (own fleet only; cross-tenant returns `404`).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Fleet details returned"),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Forbidden for this role", content = @Content),
            @ApiResponse(responseCode = "404", description = "Fleet not found or outside caller tenant",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @GetMapping("/{id}")
    public ResponseEntity<FleetDto> getFleetById(
            @Parameter(description = "Fleet UUID") @PathVariable UUID id) {
        return ResponseEntity.ok(fleetService.getFleetById(id));
    }

    @Operation(
            summary = "Update a fleet's institutional pricing policy",
            description = "Role: `PLATFORM_ADMIN`. Updates base per-km fee, refrigerated per-km fee, and parcel value percentage fee for the fleet.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Pricing policy updated"),
            @ApiResponse(responseCode = "400", description = "Invalid pricing values",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Only Platform Admins can update instance pricing policies", content = @Content),
            @ApiResponse(responseCode = "404", description = "Fleet not found",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @PutMapping("/{id}/pricing-policy")
    public ResponseEntity<InstancePricePolicyDto> updatePricingPolicy(
            @Parameter(description = "Fleet UUID") @PathVariable UUID id,
            @Valid @RequestBody InstancePricePolicyDto dto) {
        return ResponseEntity.ok(fleetService.updateInstancePricePolicy(id, dto));
    }
}
