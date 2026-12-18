package com.tahelaev.tahelaev.controller;

import com.tahelaev.tahelaev.dto.ErrorResponseDto;
import com.tahelaev.tahelaev.dto.MonthlyRevenueReportDto;
import com.tahelaev.tahelaev.dto.PricePreviewRequestDto;
import com.tahelaev.tahelaev.dto.PricePreviewResponseDto;
import com.tahelaev.tahelaev.dto.PlatformFeeUpdateDto;
import com.tahelaev.tahelaev.dto.PlatformPricePolicyDto;
import com.tahelaev.tahelaev.service.PricingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/pricing")
@RequiredArgsConstructor
@Tag(name = "Pricing & Reports")
public class PricingController {

    private final PricingService pricingService;

    @Operation(
            summary = "Calculate itemized delivery price preview",
            description = "US07 / BR7. Computes an itemized cost breakdown (transport fee, refrigeration, institutional fee, IVA, and total with half-up rounding) before order confirmation. Roles: `END_USER` or `SYSTEM_ADMIN`.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Price preview calculated"),
            @ApiResponse(responseCode = "400", description = "Validation or business rule error",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Forbidden for this role", content = @Content),
            @ApiResponse(responseCode = "404", description = "Fleet not found",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @PostMapping("/preview")
    public ResponseEntity<PricePreviewResponseDto> getPricePreview(@Valid @RequestBody PricePreviewRequestDto request) {
        return ResponseEntity.ok(pricingService.calculatePricePreview(request));
    }

    @Operation(
            summary = "Get monthly usage and revenue report for a fleet",
            description = "US12 / BR14. Counts only `DELIVERED` orders and robots with at least one completed delivery in the requested month. Roles: `PLATFORM_ADMIN` (any fleet) or `SYSTEM_ADMIN` (own fleet via session; cross-tenant returns `404`).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Monthly revenue report returned"),
            @ApiResponse(responseCode = "400", description = "Invalid year or month",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Forbidden for this role",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "404", description = "Fleet not found or outside caller tenant",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @GetMapping("/reports/{fleetId}")
    public ResponseEntity<MonthlyRevenueReportDto> getMonthlyReport(
            @Parameter(description = "Fleet UUID") @PathVariable UUID fleetId,
            @Parameter(description = "Calendar year (e.g. `2026`)", example = "2026") @RequestParam int year,
            @Parameter(description = "Calendar month (`1`–`12`)", example = "12") @RequestParam int month,
            @Parameter(description = "Optional caller role header (`PLATFORM_ADMIN` / `PLATFORM_MANAGER`)") @RequestHeader(value = "X-User-Role", required = false) String role) {
        requirePlatformAdmin(role);
        return ResponseEntity.ok(pricingService.generateMonthlyReport(fleetId, year, month));
    }

    @Operation(
            summary = "Get monthly revenue reports for all fleets",
            description = "US12 / BR14. Role: `PLATFORM_ADMIN`. Returns aggregated monthly usage and revenue reports across every hospital fleet.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Monthly revenue reports returned"),
            @ApiResponse(responseCode = "400", description = "Invalid year or month",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Only Platform Admins can access platform-wide revenue",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @GetMapping("/reports")
    public ResponseEntity<java.util.List<MonthlyRevenueReportDto>> getAllMonthlyReports(
            @Parameter(description = "Calendar year (e.g. `2026`)", example = "2026") @RequestParam int year,
            @Parameter(description = "Calendar month (`1`–`12`)", example = "12") @RequestParam int month,
            @Parameter(description = "Optional caller role header (`PLATFORM_ADMIN` / `PLATFORM_MANAGER`)") @RequestHeader(value = "X-User-Role", required = false) String role) {
        requirePlatformAdmin(role);
        return ResponseEntity.ok(pricingService.getMonthlyReports(year, month));
    }

    @Operation(
            summary = "Update global platform fee policy",
            description = "US12. Role: `PLATFORM_ADMIN`. Updates monthly fees per active standard/refrigerated robot and percentage fees on mileage and parcel value.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Platform fee policy updated"),
            @ApiResponse(responseCode = "400", description = "Validation error",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Only Platform Admins can update platform fees",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "404", description = "Platform manager policy not found",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @PutMapping("/platform-fees")
    public ResponseEntity<PlatformPricePolicyDto> updatePlatformFees(
            @Valid @RequestBody PlatformFeeUpdateDto request,
            @Parameter(description = "Optional caller role header (`PLATFORM_ADMIN` / `PLATFORM_MANAGER`)") @RequestHeader(value = "X-User-Role", required = false) String role) {
        requirePlatformAdmin(role);
        return ResponseEntity.ok(pricingService.updatePlatformFees(request));
    }

    private static void requirePlatformAdmin(String role) {
        if (role != null && !"PLATFORM_ADMIN".equalsIgnoreCase(role)
                && !"PLATFORM_MANAGER".equalsIgnoreCase(role)) {
            throw new com.tahelaev.tahelaev.exception.ForbiddenOperationException(
                    "Only Platform Admins can access platform revenue");
        }
    }
}
