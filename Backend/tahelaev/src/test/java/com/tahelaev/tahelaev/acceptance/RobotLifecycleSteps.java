package com.tahelaev.tahelaev.acceptance;

import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.RobotLifecycleLog;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.dto.RobotDto;
import com.tahelaev.tahelaev.dto.RobotLifecycleUpdateDto;
import com.tahelaev.tahelaev.exception.ConflictException;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.enums.Size;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotLifecycleLogRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.service.AlertService;
import com.tahelaev.tahelaev.service.FleetLiveUpdatePublisher;
import com.tahelaev.tahelaev.service.RobotService;
import io.cucumber.java.Before;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class RobotLifecycleSteps {

    private RobotRepository robotRepository;
    private RobotLifecycleLogRepository robotLifecycleLogRepository;
    private FleetRepository fleetRepository;
    private AlertService alertService;
    private RobotService robotService;

    private Standard robot;
    private RobotDto resultDto;
    private Exception caughtException;
    private List<RobotLifecycle> allowedTransitions;

    @Before
    public void setUp() {
        robotRepository = mock(RobotRepository.class);
        robotLifecycleLogRepository = mock(RobotLifecycleLogRepository.class);
        fleetRepository = mock(FleetRepository.class);
        alertService = mock(AlertService.class);
        robotService = new RobotService(
                robotRepository,
                fleetRepository,
                alertService,
                robotLifecycleLogRepository,
                mock(ParcelRepository.class),
                mock(FleetLiveUpdatePublisher.class),
                Clock.fixed(Instant.parse("2026-12-10T10:00:00Z"), ZoneOffset.UTC),
                null
        );
        resultDto = null;
        caughtException = null;
        allowedTransitions = null;
    }

    @Given("a robot {string} exists in lifecycle state {string}")
    public void aRobotExistsInLifecycleState(String name, String state) {
        RobotLifecycle lifecycle = RobotLifecycle.valueOf(state);
        Fleet fleet = Fleet.builder().id(UUID.randomUUID()).fleetName("Hospital").build();
        robot = Standard.builder()
                .id(UUID.randomUUID())
                .name(name)
                .fleet(fleet)
                .lifecycle(lifecycle)
                .status(lifecycle == RobotLifecycle.ACTIVE ? RobotStatus.IDLE : RobotStatus.OFFLINE)
                .maxSpeedKm(15.0f)
                .maxWeight(10.0f)
                .cargoSpaceLiters(20.0)
                .build();

        when(robotRepository.findByIdAndFleetId(robot.getId(), fleet.getId())).thenReturn(Optional.of(robot));
        when(robotRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(robotLifecycleLogRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Given("a robot {string} is in lifecycle state {string} with an active delivery")
    public void aRobotIsInLifecycleStateWithAnActiveDelivery(String name, String state) {
        aRobotExistsInLifecycleState(name, state);
        Parcel activeParcel = Parcel.builder()
                .id(100L)
                .trackingCode("O-100")
                .pickupCode("1234")
                .size(Size.S)
                .weight(1.0f)
                .deliveryAddress("Ward 3")
                .pickupAddress("Pharmacy")
                .status(ParcelStatus.IN_TRANSIT)
                .build();
        robot.setStatus(RobotStatus.EN_ROUTE);
        robot.setCurrentParcel(activeParcel);
    }

    @When("the System Admin transitions the robot lifecycle to {string} by {string}")
    public void theSystemAdminTransitionsTheRobotLifecycleToBy(String targetState, String actor) {
        RobotLifecycleUpdateDto request = RobotLifecycleUpdateDto.builder()
                .lifecycle(RobotLifecycle.valueOf(targetState))
                .changedBy(actor)
                .build();
        resultDto = robotService.updateLifecycle(robot.getId(), robot.getFleet().getId(), request);
    }

    @When("the System Admin attempts to transition the robot lifecycle to {string}")
    public void theSystemAdminAttemptsToTransitionTheRobotLifecycleTo(String targetState) {
        try {
            RobotLifecycleUpdateDto request = new RobotLifecycleUpdateDto(RobotLifecycle.valueOf(targetState));
            resultDto = robotService.updateLifecycle(robot.getId(), robot.getFleet().getId(), request);
        } catch (Exception ex) {
            caughtException = ex;
        }
    }

    @When("the System Admin requests the allowed lifecycle transitions")
    public void theSystemAdminRequestsTheAllowedLifecycleTransitions() {
        allowedTransitions = robotService.getAllowedLifecycleTransitions(robot.getId(), robot.getFleet().getId());
    }

    @Then("the robot lifecycle state becomes {string}")
    public void theRobotLifecycleStateBecomes(String expectedState) {
        assertNotNull(resultDto);
        assertEquals(RobotLifecycle.valueOf(expectedState), resultDto.getLifecycle());
    }

    @Then("the robot operational status becomes {string}")
    public void theRobotOperationalStatusBecomes(String expectedStatus) {
        assertNotNull(resultDto);
        assertEquals(RobotStatus.valueOf(expectedStatus), resultDto.getStatus());
    }

    @Then("an audit log entry is recorded from {string} to {string} by {string}")
    public void anAuditLogEntryIsRecordedFromToBy(String from, String to, String actor) {
        ArgumentCaptor<RobotLifecycleLog> captor = ArgumentCaptor.forClass(RobotLifecycleLog.class);
        verify(robotLifecycleLogRepository).save(captor.capture());
        RobotLifecycleLog log = captor.getValue();
        assertEquals(RobotLifecycle.valueOf(from), log.getFromLifecycle());
        assertEquals(RobotLifecycle.valueOf(to), log.getToLifecycle());
        assertEquals(actor, log.getChangedBy());
        assertNotNull(log.getChangedAt());
    }

    @Then("the transition is rejected with HTTP 409 and message {string}")
    public void theTransitionIsRejectedWithHttp409AndMessage(String expectedMessage) {
        assertNotNull(caughtException, "Expected an exception to be thrown");
        assertEquals(ConflictException.class, caughtException.getClass());
        assertEquals(expectedMessage, caughtException.getMessage());
    }

    @Then("the robot lifecycle state remains {string}")
    public void theRobotLifecycleStateRemains(String expectedState) {
        assertEquals(RobotLifecycle.valueOf(expectedState), robot.getLifecycle());
    }

    @Then("the allowed next states are {string}")
    public void theAllowedNextStatesAre(String expectedCsv) {
        List<RobotLifecycle> expected = Arrays.stream(expectedCsv.split(","))
                .map(String::trim)
                .map(RobotLifecycle::valueOf)
                .toList();
        assertEquals(expected, allowedTransitions);
    }
}