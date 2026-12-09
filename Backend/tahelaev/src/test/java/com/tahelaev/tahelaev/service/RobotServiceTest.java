package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Location;
import com.tahelaev.tahelaev.domain.Refrigerated;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.dto.RobotCreateRequestDto;
import com.tahelaev.tahelaev.dto.RobotDto;
import com.tahelaev.tahelaev.dto.RobotLifecycleUpdateDto;
import com.tahelaev.tahelaev.dto.RobotTelemetryDto;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.repository.RobotRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RobotServiceTest {

    @Mock
    private RobotRepository robotRepository;

    @InjectMocks
    private RobotService robotService;

    @Test
    void getFleetRobots_appliesTypeStatusAndLifecycleFilters() {
        UUID fleetId = UUID.randomUUID();
        Robot matching = standard(fleetId, RobotStatus.IDLE, RobotLifecycle.ACTIVE);
        Robot wrongType = refrigerated(fleetId, RobotStatus.IDLE, RobotLifecycle.ACTIVE);
        Robot wrongStatus = standard(fleetId, RobotStatus.OFFLINE, RobotLifecycle.ACTIVE);
        Robot wrongLifecycle = standard(fleetId, RobotStatus.IDLE, RobotLifecycle.RETIRED);
        when(robotRepository.findByFleetId(fleetId))
                .thenReturn(List.of(matching, wrongType, wrongStatus, wrongLifecycle));

        List<RobotDto> result = robotService.getFleetRobots(
                fleetId, "standard", RobotStatus.IDLE, RobotLifecycle.ACTIVE);

        assertThat(result).singleElement().satisfies(dto -> {
            assertThat(dto.getId()).isEqualTo(matching.getId());
            assertThat(dto.getRobotType()).isEqualTo("STANDARD");
        });
    }

    @Test
    void getFleetRobots_withBlankOptionalType_returnsAllMatchingStatusAndLifecycle() {
        UUID fleetId = UUID.randomUUID();
        Robot first = standard(fleetId, RobotStatus.IDLE, RobotLifecycle.ACTIVE);
        Robot second = refrigerated(fleetId, RobotStatus.IDLE, RobotLifecycle.ACTIVE);
        when(robotRepository.findByFleetId(fleetId)).thenReturn(List.of(first, second));

        assertThat(robotService.getFleetRobots(fleetId, "  ", RobotStatus.IDLE, RobotLifecycle.ACTIVE))
                .hasSize(2);
    }

    @Test
    void getFleetRobots_withoutFilters_mapsEveryRobot() {
        UUID fleetId = UUID.randomUUID();
        when(robotRepository.findByFleetId(fleetId)).thenReturn(List.of(standard(fleetId, null, null)));

        assertThat(robotService.getFleetRobots(fleetId, null, null, null)).hasSize(1);
    }

    @Test
    void getRobotById_returnsMappedRobotWhenItBelongsToFleet() {
        UUID fleetId = UUID.randomUUID();
        Robot robot = refrigerated(fleetId, RobotStatus.IDLE, RobotLifecycle.ACTIVE);
        when(robotRepository.findByIdAndFleetId(robot.getId(), fleetId)).thenReturn(Optional.of(robot));

        RobotDto result = robotService.getRobotById(robot.getId(), fleetId);

        assertThat(result.getId()).isEqualTo(robot.getId());
        assertThat(result.getRobotType()).isEqualTo("REFRIGERATED");
        assertThat(result.getMinTempC()).isEqualTo(-5f);
        assertThat(result.getLocation().getLatitude()).isEqualTo(40.6);
    }

    @Test
    void getRobotById_whenRobotDoesNotBelongToFleet_throwsNotFound() {
        UUID fleetId = UUID.randomUUID();
        UUID robotId = UUID.randomUUID();
        when(robotRepository.findByIdAndFleetId(robotId, fleetId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> robotService.getRobotById(robotId, fleetId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Robot not found");
    }

    @Test
    void toDto_mapsNullableRelationshipsAndRefrigeratedValues() {
        Robot robot = refrigerated(null, null, null);
        robot.setLocation(null);
        robot.setFleet(null);
        robot.setCurrentParcel(null);

        RobotDto result = robotService.toDto(robot);

        assertThat(result.getLocation()).isNull();
        assertThat(result.getFleetId()).isNull();
        assertThat(result.getCurrentParcelId()).isNull();
        assertThat(result.getMaxTempC()).isEqualTo(5f);
    }

    @Test
    void unsupportedRobotOperations_areExplicitlyReported() {
        UUID robotId = UUID.randomUUID();
        RobotCreateRequestDto create = RobotCreateRequestDto.builder().build();
        RobotLifecycleUpdateDto lifecycle = RobotLifecycleUpdateDto.builder().build();
        RobotTelemetryDto telemetry = RobotTelemetryDto.builder().build();

        assertUnsupported(() -> robotService.registerRobot(create));
        assertUnsupported(() -> robotService.updateLifecycle(robotId, lifecycle));
        assertUnsupported(() -> robotService.deleteRobot(robotId));
        assertUnsupported(() -> robotService.updateTelemetry(robotId, telemetry));
        assertUnsupported(() -> robotService.pauseRobot(robotId));
        assertUnsupported(() -> robotService.resumeRobot(robotId));
    }

    private static void assertUnsupported(org.assertj.core.api.ThrowableAssert.ThrowingCallable operation) {
        assertThatThrownBy(operation).isInstanceOf(UnsupportedOperationException.class)
                .hasMessage("Not implemented yet");
    }

    private static Robot standard(UUID fleetId, RobotStatus status, RobotLifecycle lifecycle) {
        return Standard.builder().id(UUID.randomUUID()).name("Standard")
                .fleet(fleetId == null ? null : Fleet.builder().id(fleetId).build())
                .status(status).lifecycle(lifecycle).location(Location.builder().latitude(40.6).longitude(-8.6).build())
                .build();
    }

    private static Robot refrigerated(UUID fleetId, RobotStatus status, RobotLifecycle lifecycle) {
        return Refrigerated.builder().id(UUID.randomUUID()).name("Refrigerated")
                .fleet(fleetId == null ? null : Fleet.builder().id(fleetId).build())
                .status(status).lifecycle(lifecycle).minTempC(-5f).maxTempC(5f)
                .targetTempC(2f).currentTempC(3f)
                .location(Location.builder().latitude(40.6).longitude(-8.6).build()).build();
    }
}
