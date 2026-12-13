package com.tahelaev.tahelaev.controller;

import com.tahelaev.tahelaev.dto.DispatchOverrideLogDto;
import com.tahelaev.tahelaev.auth.AuthenticatedUser;
import com.tahelaev.tahelaev.dto.ManualReassignRequestDto;
import com.tahelaev.tahelaev.dto.ParcelCreateRequestDto;
import com.tahelaev.tahelaev.dto.ParcelDto;
import com.tahelaev.tahelaev.dto.ParcelPriorityUpdateDto;
import com.tahelaev.tahelaev.dto.ParcelStatusChangeDto;
import com.tahelaev.tahelaev.dto.ParcelStatusUpdateDto;
import com.tahelaev.tahelaev.service.DispatchService;
import com.tahelaev.tahelaev.service.ParcelService;
import com.tahelaev.tahelaev.service.ParcelStatusStream;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestAttribute;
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
public class ParcelController {

    /** Retained only as a source-compatibility constant for older tests; authentication uses the session. */
    static final String USER_HEADER = "X-User-Id";

    private final ParcelService parcelService;
    private final DispatchService dispatchService;
    private final ParcelStatusStream parcelStatusStream;

    @PostMapping
    public ResponseEntity<ParcelDto> createParcel(
            @Valid @RequestBody ParcelCreateRequestDto request,
            @RequestAttribute(value = AuthenticatedUser.SESSION_ATTRIBUTE, required = false) AuthenticatedUser user) {
        // BR10: an End User always orders for themselves from their own hospital.
        // Trust the session over any ids the client put in the body.
        if (user != null && "END_USER".equals(user.role())) {
            request.setEndUserId(user.id());
            if (user.fleetId() != null) request.setFleetId(user.fleetId());
        }
        ParcelDto parcel = parcelService.createParcel(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(parcel);
    }

    @GetMapping("/{id}")
    public ResponseEntity<ParcelDto> getParcelById(
            @PathVariable Long id,
            @RequestAttribute(value = AuthenticatedUser.SESSION_ATTRIBUTE, required = false) AuthenticatedUser user,
            @RequestHeader(value = USER_HEADER, required = false) UUID legacyUserId) {
        if (user != null && "PLATFORM_ADMIN".equals(user.role())) return ResponseEntity.ok(parcelService.getParcelById(id));
        return ResponseEntity.ok(parcelService.getParcelForUser(id, callerId(user, legacyUserId)));
    }

    @GetMapping("/track/{trackingCode}")
    public ResponseEntity<ParcelDto> getParcelByTrackingCode(
            @PathVariable String trackingCode,
            @RequestAttribute(value = AuthenticatedUser.SESSION_ATTRIBUTE, required = false) AuthenticatedUser user,
            @RequestHeader(value = USER_HEADER, required = false) UUID legacyUserId) {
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

    @GetMapping("/fleet/{fleetId}")
    public ResponseEntity<List<ParcelDto>> getParcelsByFleet(@PathVariable UUID fleetId) {
        return ResponseEntity.ok(parcelService.getParcelsByFleet(fleetId));
    }

    @GetMapping("/user/{userId}")
    public ResponseEntity<List<ParcelDto>> getParcelsByUser(@PathVariable UUID userId) {
        return ResponseEntity.ok(parcelService.getParcelsByEndUser(userId));
    }

    /** Live status of an open order page (US08, SLO6); same visibility rules as GET /{id}. */
    @GetMapping(path = "/{id}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamStatus(@PathVariable Long id,
            @RequestAttribute(value = AuthenticatedUser.SESSION_ATTRIBUTE, required = false) AuthenticatedUser user,
            @RequestHeader(value = USER_HEADER, required = false) UUID legacyUserId) {
        ParcelDto parcel = user != null && "PLATFORM_ADMIN".equals(user.role())
                ? parcelService.getParcelById(id)
                : parcelService.getParcelForUser(id, callerId(user, legacyUserId));
        return parcelStatusStream.subscribe(id, currentStatus(parcel));
    }

    /** The status the page starts from: the latest change on record, or the order itself if none. */
    private static ParcelStatusChangeDto currentStatus(ParcelDto parcel) {
        if (parcel == null) return null;
        List<ParcelStatusChangeDto> history = parcel.getStatusHistory();
        LocalDateTime changedAt = history == null || history.isEmpty()
                ? parcel.getCreatedAt()
                : history.get(history.size() - 1).getChangedAt();
        return new ParcelStatusChangeDto(parcel.getStatus(), changedAt);
    }

    @PostMapping("/{id}/cancel")
    public ResponseEntity<ParcelDto> cancelParcel(
            @PathVariable Long id,
            @RequestAttribute(value = AuthenticatedUser.SESSION_ATTRIBUTE, required = false) AuthenticatedUser user,
            @RequestHeader(value = USER_HEADER, required = false) UUID legacyUserId) {
        return ResponseEntity.ok(parcelService.cancelParcel(id, callerId(user, legacyUserId)));
    }

    private static UUID callerId(AuthenticatedUser user, UUID legacyUserId) {
        UUID id = user == null ? legacyUserId : user.id();
        if (id == null) throw new IllegalArgumentException("Authenticated user is required");
        return id;
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<ParcelDto> updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody ParcelStatusUpdateDto request) {
        return ResponseEntity.ok(parcelService.updateStatus(id, request));
    }

    @PostMapping("/{id}/reassign")
    public ResponseEntity<ParcelDto> reassignParcel(
            @PathVariable Long id,
            @Valid @RequestBody ManualReassignRequestDto request) {
        return ResponseEntity.ok(dispatchService.manualReassignAndGetDto(
                id,
                request.getNewRobotId(),
                request.getNote(),
                request.getSystemAdminId()));
    }

    @PatchMapping("/{id}/priority")
    public ResponseEntity<ParcelDto> updatePriority(
            @PathVariable Long id,
            @Valid @RequestBody ParcelPriorityUpdateDto request,
            @RequestParam(required = false) UUID systemAdminId) {
        return ResponseEntity.ok(dispatchService.reprioritizeOrder(id, request.getUrgent(), systemAdminId));
    }

    @GetMapping("/{id}/reassignments")
    public ResponseEntity<List<DispatchOverrideLogDto>> getReassignmentLogs(@PathVariable Long id) {
        return ResponseEntity.ok(dispatchService.getReassignmentLogs(id));
    }

    @PostMapping("/{id}/dispatch")
    public ResponseEntity<ParcelDto> dispatchParcel(@PathVariable Long id) {
        return ResponseEntity.ok(parcelService.toDto(dispatchService.dispatchParcelById(id)));
    }

    @PostMapping("/fleet/{fleetId}/dispatch-waiting")
    public ResponseEntity<List<ParcelDto>> dispatchWaitingOrders(@PathVariable UUID fleetId) {
        List<ParcelDto> result = dispatchService.processWaitingOrders(fleetId).stream()
                .map(parcelService::toDto)
                .toList();
        return ResponseEntity.ok(result);
    }
}
