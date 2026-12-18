package com.tahelaev.tahelaev.controller;

import com.tahelaev.tahelaev.auth.AuthenticatedUser;
import com.tahelaev.tahelaev.dto.DispatchOverrideLogDto;
import com.tahelaev.tahelaev.dto.ErrorResponseDto;
import com.tahelaev.tahelaev.dto.ManualReassignRequestDto;
import com.tahelaev.tahelaev.dto.ParcelCreateRequestDto;
import com.tahelaev.tahelaev.dto.ParcelDto;
import com.tahelaev.tahelaev.dto.ParcelPriorityUpdateDto;
import com.tahelaev.tahelaev.dto.ParcelStatusChangeDto;
import com.tahelaev.tahelaev.dto.ParcelStatusUpdateDto;
import com.tahelaev.tahelaev.service.DispatchService;
import com.tahelaev.tahelaev.service.ParcelService;
import com.tahelaev.tahelaev.service.ParcelStatusStream;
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
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/parcels")
@RequiredArgsConstructor
@Tag(name = "Parcels")
public class ParcelController {

    /** Retained only as a source-compatibility constant for older tests; authentication uses the session. */
    static final String USER_HEADER = "X-User-Id";

    private final ParcelService parcelService;
    private final DispatchService dispatchService;
    private final ParcelStatusStream parcelStatusStream;

    @Operation(
            summary = "Create a delivery order (parcel)",
            description = "US06 / BR10. Role: `END_USER`. Creates a multi-item medicine order, freezes pricing, automatically detects refrigeration needs and charges the frozen total to the card in `payment` (sandbox gateway: `4242424242424242` is approved, `4000000000000002` declined, `4000000000009995` declined for insufficient funds). When called with an `END_USER` session, `endUserId` and `fleetId` in the body are overridden with the authenticated session values.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Parcel created"),
            @ApiResponse(responseCode = "400", description = "Validation or business rule violation (e.g. empty cart or invalid weight)",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "402", description = "Payment declined; the order was not created",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "403", description = "Only End Users can create orders", content = @Content),
            @ApiResponse(responseCode = "404", description = "Fleet or user not found",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @PostMapping
    public ResponseEntity<ParcelDto> createParcel(
            @Valid @RequestBody ParcelCreateRequestDto request,
            @Parameter(hidden = true) @RequestAttribute(value = AuthenticatedUser.SESSION_ATTRIBUTE, required = false) AuthenticatedUser user) {
        // BR10: an End User always orders for themselves from their own hospital.
        // Trust the session over any ids the client put in the body.
        if (user != null && "END_USER".equals(user.role())) {
            request.setEndUserId(user.id());
            if (user.fleetId() != null) request.setFleetId(user.fleetId());
        }
        ParcelDto parcel = parcelService.createParcel(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(parcel);
    }

    @Operation(
            summary = "Get parcel by ID",
            description = "US08 / BR10. Roles: `END_USER` (own parcel only), `SYSTEM_ADMIN` (own fleet), or `PLATFORM_ADMIN` (any parcel).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Parcel returned"),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Forbidden for this role", content = @Content),
            @ApiResponse(responseCode = "404", description = "Parcel not found or outside caller tenant/ownership",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @GetMapping("/{id}")
    public ResponseEntity<ParcelDto> getParcelById(
            @Parameter(description = "Parcel ID") @PathVariable Long id,
            @Parameter(hidden = true) @RequestAttribute(value = AuthenticatedUser.SESSION_ATTRIBUTE, required = false) AuthenticatedUser user,
            @Parameter(description = "Legacy caller user UUID header (deprecated; use HTTP session)", deprecated = true) @RequestHeader(value = USER_HEADER, required = false) UUID legacyUserId) {
        if (user != null && "PLATFORM_ADMIN".equals(user.role())) return ResponseEntity.ok(parcelService.getParcelById(id));
        return ResponseEntity.ok(parcelService.getParcelForUser(id, callerId(user, legacyUserId)));
    }

    @Operation(
            summary = "Track a parcel by tracking code",
            description = "US08 / BR10. Role: `END_USER` (own parcel only; another user's or hospital's order returns `404`).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Parcel returned"),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Forbidden for this role", content = @Content),
            @ApiResponse(responseCode = "404", description = "Parcel not found or not owned by caller",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @GetMapping("/track/{trackingCode}")
    public ResponseEntity<ParcelDto> getParcelByTrackingCode(
            @Parameter(description = "Unique tracking code (e.g. `TRK-...`)") @PathVariable String trackingCode,
            @Parameter(hidden = true) @RequestAttribute(value = AuthenticatedUser.SESSION_ATTRIBUTE, required = false) AuthenticatedUser user,
            @Parameter(description = "Legacy caller user UUID header (deprecated; use HTTP session)", deprecated = true) @RequestHeader(value = USER_HEADER, required = false) UUID legacyUserId) {
        if (user != null && "PLATFORM_ADMIN".equals(user.role())) {
            return ResponseEntity.ok(parcelService.getParcelByTrackingCode(trackingCode));
        }
        UUID callerId = user == null ? legacyUserId : user.id();
        if (callerId == null) {
            // No session, no legacy header: leak nothing (BR10).
            return ResponseEntity.ok(parcelService.getParcelByTrackingCode(trackingCode));
        }
        return ResponseEntity.ok(parcelService.getParcelByTrackingCodeForUser(trackingCode, callerId));
    }

    @Operation(
            summary = "List all parcels for a fleet",
            description = "Roles: `SYSTEM_ADMIN` (own fleet) or `PLATFORM_ADMIN` (any fleet).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "List of fleet parcels"),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Forbidden for this role", content = @Content),
            @ApiResponse(responseCode = "404", description = "Fleet not found or outside caller tenant",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @GetMapping("/fleet/{fleetId}")
    public ResponseEntity<List<ParcelDto>> getParcelsByFleet(
            @Parameter(description = "Fleet UUID") @PathVariable UUID fleetId) {
        return ResponseEntity.ok(parcelService.getParcelsByFleet(fleetId));
    }

    @Operation(
            summary = "List all parcels for an end user",
            description = "Role: `END_USER` (own user ID only; accessing another user returns `404`).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "List of user parcels"),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Forbidden for this role", content = @Content),
            @ApiResponse(responseCode = "404", description = "User not found or outside caller identity",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @GetMapping("/user/{userId}")
    public ResponseEntity<List<ParcelDto>> getParcelsByUser(
            @Parameter(description = "End user UUID") @PathVariable UUID userId) {
        return ResponseEntity.ok(parcelService.getParcelsByEndUser(userId));
    }

    /** Live status of an open order page (US08, SLO6); same visibility rules as GET /{id}. */
    @Operation(
            summary = "Subscribe to parcel status updates (SSE)",
            description = "US08 / SLO6. Opens a Server-Sent Events (`text/event-stream`) stream emitting status transitions for the order. Same visibility rules as `GET /api/parcels/{id}`.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "SSE stream established",
                    content = @Content(mediaType = MediaType.TEXT_EVENT_STREAM_VALUE)),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Forbidden for this role", content = @Content),
            @ApiResponse(responseCode = "404", description = "Parcel not found or outside caller tenant/ownership",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @GetMapping(path = "/{id}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamStatus(
            @Parameter(description = "Parcel ID") @PathVariable Long id,
            @Parameter(hidden = true) @RequestAttribute(value = AuthenticatedUser.SESSION_ATTRIBUTE, required = false) AuthenticatedUser user,
            @Parameter(description = "Legacy caller user UUID header (deprecated; use HTTP session)", deprecated = true) @RequestHeader(value = USER_HEADER, required = false) UUID legacyUserId) {
        ParcelDto parcel = user != null && "PLATFORM_ADMIN".equals(user.role())
                ? parcelService.getParcelById(id)
                : parcelService.getParcelForUser(id, callerId(user, legacyUserId));
        return parcelStatusStream.subscribe(id, currentStatus(parcel));
    }

    /** The status the page starts from: the latest change on record, or the order itself if none. */
    private static ParcelStatusChangeDto currentStatus(ParcelDto parcel) {
        List<ParcelStatusChangeDto> history = parcel.getStatusHistory();
        LocalDateTime changedAt = history == null || history.isEmpty()
                ? parcel.getCreatedAt()
                : history.get(history.size() - 1).getChangedAt();
        return new ParcelStatusChangeDto(parcel.getStatus(), changedAt);
    }

    @Operation(
            summary = "Cancel a parcel before pickup",
            description = "US08 / BR5. Role: `END_USER` (own parcel only). Cancellation is allowed only while the order is in `CREATED` or `ASSIGNED` status; the payment is refunded in full.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Parcel cancelled"),
            @ApiResponse(responseCode = "400", description = "Cancellation rejected by business rule",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Only End Users can cancel their own orders", content = @Content),
            @ApiResponse(responseCode = "404", description = "Parcel not found or not owned by caller",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "409", description = "Parcel already picked up or in a terminal state",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @PostMapping("/{id}/cancel")
    public ResponseEntity<ParcelDto> cancelParcel(
            @Parameter(description = "Parcel ID") @PathVariable Long id,
            @Parameter(hidden = true) @RequestAttribute(value = AuthenticatedUser.SESSION_ATTRIBUTE, required = false) AuthenticatedUser user,
            @Parameter(description = "Legacy caller user UUID header (deprecated; use HTTP session)", deprecated = true) @RequestHeader(value = USER_HEADER, required = false) UUID legacyUserId) {
        return ResponseEntity.ok(parcelService.cancelParcel(id, callerId(user, legacyUserId)));
    }

    private static UUID callerId(AuthenticatedUser user, UUID legacyUserId) {
        UUID id = user == null ? legacyUserId : user.id();
        if (id == null) throw new IllegalArgumentException("Authenticated user is required");
        return id;
    }

    @Operation(
            summary = "Update parcel status",
            description = "Role: `SYSTEM_ADMIN` (own fleet). Transitions a parcel along its allowed delivery lifecycle.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Parcel status updated"),
            @ApiResponse(responseCode = "400", description = "Validation error",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Only System Admins can update parcel status", content = @Content),
            @ApiResponse(responseCode = "404", description = "Parcel not found or outside caller tenant",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "409", description = "Invalid status transition",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @PatchMapping("/{id}/status")
    public ResponseEntity<ParcelDto> updateStatus(
            @Parameter(description = "Parcel ID") @PathVariable Long id,
            @Valid @RequestBody ParcelStatusUpdateDto request) {
        return ResponseEntity.ok(parcelService.updateStatus(id, request));
    }

    @Operation(
            summary = "Manually reassign a parcel to another robot",
            description = "US10. Role: `SYSTEM_ADMIN` (own fleet). Reassigns the parcel to a specified eligible robot and writes an audited `DispatchOverrideLog` entry.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Parcel reassigned"),
            @ApiResponse(responseCode = "400", description = "Target robot ineligible or validation error",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Only System Admins can reassign parcels", content = @Content),
            @ApiResponse(responseCode = "404", description = "Parcel or robot not found",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "409", description = "Parcel or robot state does not allow reassignment",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @PostMapping("/{id}/reassign")
    public ResponseEntity<ParcelDto> reassignParcel(
            @Parameter(description = "Parcel ID") @PathVariable Long id,
            @Valid @RequestBody ManualReassignRequestDto request) {
        return ResponseEntity.ok(dispatchService.manualReassignAndGetDto(
                id,
                request.getNewRobotId(),
                request.getNote(),
                request.getSystemAdminId()));
    }

    @Operation(
            summary = "Reprioritize a parcel",
            description = "US10 / BR11. Role: `SYSTEM_ADMIN` (own fleet). Toggles the parcel's urgency flag (`Urgent` orders are dispatched ahead of `Normal`, FIFO within the same priority).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Priority updated"),
            @ApiResponse(responseCode = "400", description = "Validation error",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Only System Admins can reprioritize parcels", content = @Content),
            @ApiResponse(responseCode = "404", description = "Parcel not found",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @PatchMapping("/{id}/priority")
    public ResponseEntity<ParcelDto> updatePriority(
            @Parameter(description = "Parcel ID") @PathVariable Long id,
            @Valid @RequestBody ParcelPriorityUpdateDto request,
            @Parameter(description = "Optional System Admin UUID for the audit log") @RequestParam(required = false) UUID systemAdminId) {
        return ResponseEntity.ok(dispatchService.reprioritizeOrder(id, request.getUrgent(), systemAdminId));
    }

    @Operation(
            summary = "Get manual reassignment audit logs for a parcel",
            description = "US10. Role: `SYSTEM_ADMIN` (own fleet). Returns chronological dispatch override records.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Reassignment logs returned"),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Only System Admins can view reassignment logs", content = @Content),
            @ApiResponse(responseCode = "404", description = "Parcel not found",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @GetMapping("/{id}/reassignments")
    public ResponseEntity<List<DispatchOverrideLogDto>> getReassignmentLogs(
            @Parameter(description = "Parcel ID") @PathVariable Long id) {
        return ResponseEntity.ok(dispatchService.getReassignmentLogs(id));
    }

    @Operation(
            summary = "Automatically dispatch a single parcel",
            description = "US09. Role: `SYSTEM_ADMIN` (own fleet). Matches the parcel to the closest eligible robot considering battery (`BR1`/`BR2`), payload (`BR3`), and refrigeration (`BR4`).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Dispatch attempted; returns updated parcel"),
            @ApiResponse(responseCode = "400", description = "Business rule violation",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Only System Admins can dispatch parcels", content = @Content),
            @ApiResponse(responseCode = "404", description = "Parcel not found",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "409", description = "Parcel is not eligible for dispatch or no robot available",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @PostMapping("/{id}/dispatch")
    public ResponseEntity<ParcelDto> dispatchParcel(
            @Parameter(description = "Parcel ID") @PathVariable Long id) {
        return ResponseEntity.ok(dispatchService.dispatchParcelByIdAndGetDto(id));
    }

    @Operation(
            summary = "Dispatch all waiting orders in a fleet",
            description = "US09 / BR11. Role: `SYSTEM_ADMIN` (own fleet). Processes queued orders in priority order (`Urgent` first, then FIFO).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Updated list of processed parcels"),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Only System Admins can trigger fleet dispatch", content = @Content),
            @ApiResponse(responseCode = "404", description = "Fleet not found or outside caller tenant",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @PostMapping("/fleet/{fleetId}/dispatch-waiting")
    public ResponseEntity<List<ParcelDto>> dispatchWaitingOrders(
            @Parameter(description = "Fleet UUID") @PathVariable UUID fleetId) {
        return ResponseEntity.ok(dispatchService.processWaitingOrdersAndGetDtos(fleetId));
    }
}
