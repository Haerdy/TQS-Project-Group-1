package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.dto.RobotRecallRequestDto;
import com.tahelaev.tahelaev.dto.RobotRecallResponseDto;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.exception.InvalidOperationException;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class DispatchService {

    public static final String DEFAULT_RECALL_REASON = "Recalled by System Admin";
    public static final String DEFAULT_MALFUNCTION_REASON = "Robot malfunction during delivery";

    private final RobotRepository robotRepository;
    private final ParcelRepository parcelRepository;
    private final AlertService alertService;
    private final RobotService robotService;
    private final FleetLiveUpdatePublisher liveUpdatePublisher;

    public boolean dispatchOrder(Parcel parcel) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public void processWaitingOrders(UUID fleetId) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    @Transactional
    public void handleRobotMalfunction(UUID robotId, String reason) {
        Robot robot = robotRepository.findById(robotId)
                .orElseThrow(() -> new ResourceNotFoundException("Robot not found: " + robotId));

        String effectiveReason = (reason != null && !reason.isBlank())
                ? reason.trim()
                : DEFAULT_MALFUNCTION_REASON;

        Parcel affectedParcel = robot.getCurrentParcel();
        handleActiveParcelOnInterruption(affectedParcel, effectiveReason);

        robot.setCurrentParcel(null);
        robot.setCurWeight(0.0f);
        robot.setPausedAt(null);
        robot.setReturningToBase(false);
        robot.setStatus(RobotStatus.OFFLINE);
        Robot saved = robotRepository.save(robot);

        alertService.raiseRobotFailureAlert(saved, effectiveReason);
        if (saved.getFleet() != null) {
            liveUpdatePublisher.publishEvent(saved.getFleet().getId(), "robot-malfunction", robotService.toDto(saved));
        }
    }

    @Transactional
    public void recallRobot(UUID robotId, String reason) {
        recallRobotWithDetails(robotId, RobotRecallRequestDto.builder()
                .confirmed(true)
                .reason(reason)
                .build(), null);
    }

    @Transactional
    public RobotRecallResponseDto recallRobotWithDetails(UUID robotId, RobotRecallRequestDto request, UUID fleetId) {
        if (request == null || !Boolean.TRUE.equals(request.getConfirmed())) {
            throw new InvalidOperationException("Recall must be confirmed");
        }

        Robot robot = fleetId != null
                ? robotRepository.findByIdAndFleetId(robotId, fleetId)
                        .orElseThrow(() -> new ResourceNotFoundException("Robot not found: " + robotId))
                : robotRepository.findById(robotId)
                        .orElseThrow(() -> new ResourceNotFoundException("Robot not found: " + robotId));

        if (robot.getLifecycle() != RobotLifecycle.ACTIVE) {
            throw new InvalidOperationException("Only an Active robot can be recalled");
        }
        if (robot.getStatus() != RobotStatus.EN_ROUTE && robot.getStatus() != RobotStatus.PAUSED) {
            throw new InvalidOperationException("Only an En route or Paused robot can be recalled to base");
        }

        String effectiveReason = (request.getReason() != null && !request.getReason().isBlank())
                ? request.getReason().trim()
                : DEFAULT_RECALL_REASON;

        Parcel affectedParcel = robot.getCurrentParcel();
        String orderOutcome = handleActiveParcelOnInterruption(affectedParcel, effectiveReason);

        robot.setCurrentParcel(null);
        robot.setCurWeight(0.0f);
        robot.setPausedAt(null);
        robot.setReturningToBase(true);
        robot.setStatus(RobotStatus.EN_ROUTE);
        Robot savedRobot = robotRepository.save(robot);

        RobotRecallResponseDto response = RobotRecallResponseDto.builder()
                .robot(robotService.toDto(savedRobot))
                .affectedParcelId(affectedParcel != null ? affectedParcel.getId() : null)
                .affectedParcelTrackingCode(affectedParcel != null ? affectedParcel.getTrackingCode() : null)
                .affectedParcelStatus(affectedParcel != null ? affectedParcel.getStatus() : null)
                .failureReason(affectedParcel != null ? affectedParcel.getFailureReason() : null)
                .orderOutcome(orderOutcome)
                .build();

        if (savedRobot.getFleet() != null) {
            liveUpdatePublisher.publishEvent(savedRobot.getFleet().getId(), "robot-recalled", response);
        }
        return response;
    }

    public void manualReassign(Long parcelId, UUID newRobotId, String note) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    private String handleActiveParcelOnInterruption(Parcel parcel, String failureReason) {
        if (parcel == null) {
            return "No active order affected";
        }
        if (parcel.getStatus() == ParcelStatus.ASSIGNED) {
            parcel.setStatus(ParcelStatus.CREATED);
            parcel.setRobot(null);
            parcel.setEta(null);
            parcelRepository.save(parcel);
            return "Order requeued with original priority and creation time";
        }
        if (parcel.getStatus() == ParcelStatus.IN_TRANSIT) {
            parcel.setStatus(ParcelStatus.FAILED);
            parcel.setFailureReason(failureReason);
            parcel.setRobot(null);
            parcelRepository.save(parcel);
            return "Order marked as Failed: " + failureReason;
        }
        parcel.setRobot(null);
        parcelRepository.save(parcel);
        return "Order detached from robot";
    }
}
