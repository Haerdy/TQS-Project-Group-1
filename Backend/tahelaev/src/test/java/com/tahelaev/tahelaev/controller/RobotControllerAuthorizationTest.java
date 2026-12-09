package com.tahelaev.tahelaev.controller;

import com.tahelaev.tahelaev.dto.RobotCreateRequestDto;
import com.tahelaev.tahelaev.dto.RobotDto;
import com.tahelaev.tahelaev.dto.RobotLifecycleUpdateDto;
import com.tahelaev.tahelaev.dto.RobotTelemetryDto;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.service.AuthService;
import com.tahelaev.tahelaev.service.RobotService;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RobotControllerAuthorizationTest {

    private static final UUID FLEET_ID = UUID.randomUUID();
    private static final UUID ROBOT_ID = UUID.randomUUID();

    @Mock
    private RobotService robotService;
    @Mock
    private AuthService authService;
    @Mock
    private HttpSession session;

    private RobotController controller;
    private RobotDto robot;

    @BeforeEach
    void setUp() {
        controller = new RobotController(robotService, authService);
        robot = RobotDto.builder().id(ROBOT_ID).name("R-01").build();
    }

    @Test
    void readEndpointsAuthorizeTheRequestedFleetBeforeDelegating() {
        when(robotService.getFleetRobots(FLEET_ID, "STANDARD", RobotStatus.IDLE, RobotLifecycle.ACTIVE))
                .thenReturn(List.of(robot));
        when(robotService.getRobotById(ROBOT_ID, FLEET_ID)).thenReturn(robot);

        var fleetResponse = controller.getFleetRobots(FLEET_ID, "STANDARD", RobotStatus.IDLE,
                RobotLifecycle.ACTIVE, session);
        var nestedResponse = controller.getRobotById(FLEET_ID, ROBOT_ID, session);

        assertThat(fleetResponse.getBody()).containsExactly(robot);
        assertThat(nestedResponse.getBody()).isSameAs(robot);
        verify(authService, org.mockito.Mockito.times(2)).permittedFleet(FLEET_ID, session);
        verify(robotService).getRobotById(ROBOT_ID, FLEET_ID);
    }

    @Test
    void systemAdminActionsAreAuthorizedBeforeEachMutation() {
        var create = RobotCreateRequestDto.builder().name("R-02").fleetId(FLEET_ID)
                .robotType("STANDARD").maxWeight(10f).build();
        var lifecycle = RobotLifecycleUpdateDto.builder().lifecycle(RobotLifecycle.ACTIVE).build();
        var telemetry = RobotTelemetryDto.builder().battery(80f).status(RobotStatus.IDLE).build();
        when(robotService.registerRobot(create)).thenReturn(robot);
        when(robotService.updateLifecycle(ROBOT_ID, lifecycle)).thenReturn(robot);
        when(robotService.updateTelemetry(ROBOT_ID, telemetry)).thenReturn(robot);
        when(robotService.pauseRobot(ROBOT_ID)).thenReturn(robot);
        when(robotService.resumeRobot(ROBOT_ID)).thenReturn(robot);

        assertThat(controller.registerRobot(create, session).getStatusCode().value()).isEqualTo(201);
        assertThat(controller.updateLifecycle(ROBOT_ID, lifecycle, session).getBody()).isSameAs(robot);
        assertThat(controller.updateTelemetry(ROBOT_ID, telemetry, session).getBody()).isSameAs(robot);
        assertThat(controller.pauseRobot(ROBOT_ID, session).getBody()).isSameAs(robot);
        assertThat(controller.resumeRobot(ROBOT_ID, session).getBody()).isSameAs(robot);
        assertThat(controller.deleteRobot(ROBOT_ID, session).getStatusCode().value()).isEqualTo(204);

        verify(authService).requireSystemAdminForFleet(FLEET_ID, session);
        verify(authService, org.mockito.Mockito.times(5)).requireSystemAdminForRobot(ROBOT_ID, session);
        verify(robotService).deleteRobot(ROBOT_ID);
    }
}
