package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.EndUser;
import com.tahelaev.tahelaev.domain.PlatformManager;
import com.tahelaev.tahelaev.domain.SystemAdmin;
import com.tahelaev.tahelaev.exception.AuthenticationException;
import com.tahelaev.tahelaev.exception.ForbiddenOperationException;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import com.tahelaev.tahelaev.repository.UserRepository;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceUS02Test {

    private static final UUID ALFA_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID BETA_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");

    @Mock
    private UserRepository userRepository;
    @Mock
    private FleetRepository fleetRepository;
    @Mock
    private RobotRepository robotRepository;
    @Mock
    private HttpSession session;

    private AuthService authService;
    private SystemAdmin alfaAdmin;
    private Fleet alfa;
    private Fleet beta;

    @BeforeEach
    void setUp() {
        authService = new AuthService(userRepository, fleetRepository, robotRepository);
        alfa = Fleet.builder().id(ALFA_ID).fleetName("Hospital Alfa").build();
        beta = Fleet.builder().id(BETA_ID).fleetName("Hospital Beta").build();
        alfaAdmin = SystemAdmin.builder().id(UUID.randomUUID()).name("Alfa Admin")
                .email("admin@alfa.test").password("correct-password").fleet(alfa).build();
    }

    @Test
    void validSystemAdminLoginStoresIdentityAndOwnHospital() {
        when(userRepository.findByEmail("admin@alfa.test")).thenReturn(Optional.of(alfaAdmin));

        var result = authService.login(" ADMIN@ALFA.TEST ", "correct-password", session);

        assertThat(result.getRole()).isEqualTo("SYSTEM_ADMIN");
        assertThat(result.getFleetId()).isEqualTo(ALFA_ID);
        verify(session).setAttribute(AuthService.USER_ID, alfaAdmin.getId());
        verify(session).setAttribute(AuthService.ROLE, "SYSTEM_ADMIN");
        verify(session).setAttribute(AuthService.FLEET_ID, ALFA_ID);
    }

    @Test
    void wrongPasswordUsesTheSameGenericAuthenticationError() {
        when(userRepository.findByEmail("admin@alfa.test")).thenReturn(Optional.of(alfaAdmin));

        assertThatThrownBy(() -> authService.login("admin@alfa.test", "wrong-password", session))
                .isInstanceOf(AuthenticationException.class)
                .hasMessage(AuthService.INVALID_CREDENTIALS);
    }

    @Test
    void systemAdminCanAccessOnlyOwnHospital() {
        when(session.getAttribute(AuthService.USER_ID)).thenReturn(alfaAdmin.getId());
        when(session.getAttribute(AuthService.ROLE)).thenReturn("SYSTEM_ADMIN");
        when(session.getAttribute(AuthService.FLEET_ID)).thenReturn(ALFA_ID);

        assertThat(authService.permittedFleet(ALFA_ID, session)).isEqualTo(ALFA_ID);
        assertThatThrownBy(() -> authService.permittedFleet(BETA_ID, session))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void endUserCannotAccessFleetManagement() {
        when(session.getAttribute(AuthService.USER_ID)).thenReturn(UUID.randomUUID());
        when(session.getAttribute(AuthService.ROLE)).thenReturn("END_USER");

        assertThatThrownBy(() -> authService.permittedFleet(ALFA_ID, session))
                .isInstanceOf(ForbiddenOperationException.class);
    }

    @Test
    void platformAdminMustOpenOneHospitalBeforeSupportReads() {
        var platformAdmin = PlatformManager.builder().id(UUID.randomUUID()).name("Platform Admin")
                .email("platform@test").password("password").build();
        when(session.getAttribute(AuthService.USER_ID)).thenReturn(platformAdmin.getId());
        when(session.getAttribute(AuthService.ROLE)).thenReturn("PLATFORM_ADMIN");
        when(fleetRepository.findById(BETA_ID)).thenReturn(Optional.of(beta));

        authService.openSupportMode(BETA_ID, session);

        verify(session).setAttribute(AuthService.SUPPORT_FLEET_ID, BETA_ID);
        when(session.getAttribute(AuthService.SUPPORT_FLEET_ID)).thenReturn(BETA_ID);
        assertThat(authService.permittedFleet(BETA_ID, session)).isEqualTo(BETA_ID);
        assertThatThrownBy(() -> authService.permittedFleet(ALFA_ID, session))
                .isInstanceOf(ForbiddenOperationException.class);
    }

    @Test
    void logoutInvalidatesTheSession() {
        authService.logout(session);

        verify(session).invalidate();
    }

    @Test
    void loginSupportsPlatformAdminWithoutHospitalAndEndUserWithHospital() {
        var platformAdmin = PlatformManager.builder().id(UUID.randomUUID()).name("Platform Admin")
                .email("platform@test").password("password").build();
        when(userRepository.findByEmail("platform@test")).thenReturn(Optional.of(platformAdmin));

        var platformResult = authService.login("platform@test", "password", session);

        assertThat(platformResult.getRole()).isEqualTo("PLATFORM_ADMIN");
        assertThat(platformResult.getFleetId()).isNull();

        var endUser = EndUser.builder().id(UUID.randomUUID()).name("Alfa User")
                .email("user@alfa.test").password("password").address("Alfa Street")
                .fleet(alfa).build();
        when(userRepository.findByEmail("user@alfa.test")).thenReturn(Optional.of(endUser));

        var endUserResult = authService.login("user@alfa.test", "password", session);

        assertThat(endUserResult.getRole()).isEqualTo("END_USER");
        assertThat(endUserResult.getFleetId()).isEqualTo(ALFA_ID);
        assertThat(endUserResult.getAddress()).isEqualTo("Alfa Street");
    }

    @Test
    void authenticationAndRoleChecksRejectMissingOrDisallowedSessions() {
        when(session.getAttribute(AuthService.USER_ID)).thenReturn(null);

        assertThatThrownBy(() -> authService.requireUser(session))
                .isInstanceOf(ForbiddenOperationException.class)
                .hasMessage("Authentication required");

        when(session.getAttribute(AuthService.USER_ID)).thenReturn(UUID.randomUUID());
        when(session.getAttribute(AuthService.ROLE)).thenReturn("END_USER");

        assertThatThrownBy(() -> authService.requireRole(session, "SYSTEM_ADMIN"))
                .isInstanceOf(ForbiddenOperationException.class)
                .hasMessage("Access denied");
    }

    @Test
    void endUserReadAccessIsLimitedToOwnHospital() {
        when(session.getAttribute(AuthService.USER_ID)).thenReturn(UUID.randomUUID());
        when(session.getAttribute(AuthService.ROLE)).thenReturn("END_USER");
        when(session.getAttribute(AuthService.FLEET_ID)).thenReturn(ALFA_ID);

        assertThat(authService.permittedReadFleet(ALFA_ID, session)).isEqualTo(ALFA_ID);
        assertThatThrownBy(() -> authService.permittedReadFleet(BETA_ID, session))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Order not found");
    }

    @Test
    void supportModeRejectsUnknownHospital() {
        when(session.getAttribute(AuthService.USER_ID)).thenReturn(UUID.randomUUID());
        when(session.getAttribute(AuthService.ROLE)).thenReturn("PLATFORM_ADMIN");
        when(fleetRepository.findById(BETA_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.openSupportMode(BETA_ID, session))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Hospital not found");
    }

    @Test
    void robotAuthorizationRejectsUnknownRobotAndAllowsOwnedRobot() {
        when(session.getAttribute(AuthService.USER_ID)).thenReturn(alfaAdmin.getId());
        when(session.getAttribute(AuthService.ROLE)).thenReturn("SYSTEM_ADMIN");
        when(session.getAttribute(AuthService.FLEET_ID)).thenReturn(ALFA_ID);
        UUID robotId = UUID.randomUUID();

        when(robotRepository.findById(robotId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> authService.requireSystemAdminForRobot(robotId, session))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Robot not found");

        var robot = com.tahelaev.tahelaev.domain.Standard.builder()
                .id(robotId).name("R-01").fleet(alfa).build();
        when(robotRepository.findById(robotId)).thenReturn(Optional.of(robot));

        authService.requireSystemAdminForRobot(robotId, session);
    }
}
