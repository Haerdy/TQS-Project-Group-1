package com.tahelaev.tahelaev.auth;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SessionAuthInterceptorCoverageTest {
    private final UUID fleetId = UUID.randomUUID();

    @Test
    void bypassesNonApiAndAuthRoutesAndAttachesPrincipalForAuthorizedApi() throws Exception {
        SessionAuthInterceptor interceptor = new SessionAuthInterceptor(mock(RobotRepository.class), mock(ParcelRepository.class));
        assertTrue(interceptor.preHandle(request("GET", "/health", null), new MockHttpServletResponse(), new Object()));
        assertTrue(interceptor.preHandle(request("POST", "/api/auth/login", null), new MockHttpServletResponse(), new Object()));

        AuthenticatedUser user = principal("END_USER", null);
        MockHttpServletRequest request = request("GET", "/api/pricing/quote", user);
        assertTrue(interceptor.preHandle(request, new MockHttpServletResponse(), new Object()));
        assertSame(user, request.getAttribute(AuthenticatedUser.SESSION_ATTRIBUTE));
    }

    @Test
    @Requirement("TG-9")
    void registrationIsPublicButOtherApiRequestsRequireASession() throws Exception {
        SessionAuthInterceptor interceptor = new SessionAuthInterceptor(mock(RobotRepository.class), mock(ParcelRepository.class));
        assertTrue(interceptor.preHandle(request("POST", "/api/users/end-users", null), new MockHttpServletResponse(), new Object()));
        check(interceptor, "GET", "/api/users/end-users", null, false, 401);
        MockHttpServletRequest request = request("GET", "/api/users", null);
        MockHttpServletResponse response = new MockHttpServletResponse();
        assertFalse(interceptor.preHandle(request, response, new Object()));
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
    }

    @Test
    @Requirement("TG-6")
    void coversUserSimulationAndParcelRoleBranches() throws Exception {
        SessionAuthInterceptor interceptor = new SessionAuthInterceptor(mock(RobotRepository.class), mock(ParcelRepository.class));
        AuthenticatedUser platform = principal("PLATFORM_ADMIN", null);
        AuthenticatedUser system = principal("SYSTEM_ADMIN", null);
        AuthenticatedUser endUser = principal("END_USER", null);
        AuthenticatedUser unknownRole = principal("AUDITOR", null);

        check(interceptor, "GET", "/api/users", platform, true, 200);
        check(interceptor, "POST", "/api/users", platform, false, 403);
        check(interceptor, "GET", "/api/users", system, true, 200);
        check(interceptor, "POST", "/api/users/" + system.id(), system, false, 403);
        check(interceptor, "GET", "/api/users/" + endUser.id() + "/details", endUser, true, 200);
        check(interceptor, "GET", "/api/users/" + UUID.randomUUID(), endUser, false, 403);
        check(interceptor, "GET", "/api/users/", endUser, false, 403);
        check(interceptor, "GET", "/api/simulation/run", system, true, 200);
        check(interceptor, "GET", "/api/simulation/run", endUser, false, 403);
        check(interceptor, "GET", "/api/parcels/track/ABC", endUser, true, 200);
        check(interceptor, "POST", "/api/parcels/track/ABC", endUser, false, 403);
        check(interceptor, "GET", "/api/parcels/fleet/" + fleetId, system, true, 200);
        check(interceptor, "POST", "/api/parcels/fleet/" + fleetId, system, false, 403);
        check(interceptor, "POST", "/api/parcels", unknownRole, false, 403);
        check(interceptor, "GET", "/api/parcels/1/events", platform, true, 200);
        check(interceptor, "GET", "/api/medicines", endUser, true, 200);
        check(interceptor, "GET", "/api/medicines", platform, true, 200);
        check(interceptor, "POST", "/api/medicines", endUser, false, 403);
    }

    @Test
    @Requirement("TG-9")
    void exercisesRoleMethodMatrixAndRejectsUnknownApiPaths() throws Exception {
        SessionAuthInterceptor interceptor = new SessionAuthInterceptor(mock(RobotRepository.class), mock(ParcelRepository.class));
        AuthenticatedUser platform = principal("PLATFORM_ADMIN", null);
        AuthenticatedUser system = principal("SYSTEM_ADMIN", fleetId);
        AuthenticatedUser globalSystem = principal("SYSTEM_ADMIN", null);
        AuthenticatedUser endUser = principal("END_USER", fleetId);
        AuthenticatedUser unassignedEndUser = principal("END_USER", null);

        check(interceptor, "GET", "/api/fleets", platform, true, 200);
        check(interceptor, "POST", "/api/fleets", platform, true, 200);
        check(interceptor, "GET", "/api/fleets/" + fleetId, system, true, 200);
        check(interceptor, "GET", "/api/fleets/" + fleetId + "/pricing-policy", system, false, 403);
        check(interceptor, "POST", "/api/robots", system, true, 200);
        check(interceptor, "GET", "/api/robots", platform, true, 200);
        check(interceptor, "POST", "/api/robots", platform, false, 403);
        check(interceptor, "GET", "/api/alerts", system, true, 200);
        check(interceptor, "GET", "/api/alerts", platform, false, 403);
        check(interceptor, "POST", "/api/pricing/platform-fees", platform, true, 200);
        check(interceptor, "GET", "/api/pricing/reports", platform, true, 200);
        check(interceptor, "GET", "/api/pricing/reports/" + fleetId, system, true, 200);
        check(interceptor, "GET", "/api/pricing/reports", system, false, 403);
        check(interceptor, "GET", "/api/parcels/fleet/" + fleetId, system, true, 200);
        check(interceptor, "GET", "/api/parcels/user/" + UUID.randomUUID(), endUser, false, 404);
        check(interceptor, "GET", "/api/parcels/1", unassignedEndUser, true, 200);
        check(interceptor, "POST", "/api/parcels", endUser, true, 200);
        check(interceptor, "POST", "/api/parcels/1/cancel", unassignedEndUser, true, 200);
        check(interceptor, "POST", "/api/parcels/1/cancel", globalSystem, false, 403);
        check(interceptor, "DELETE", "/api/unknown", platform, false, 403);
    }

    @Test
    @Requirement("TG-9")
    void tenantResolutionCoversFleetPathsRobotAndParcelLookupFailures() throws Exception {
        RobotRepository robots = mock(RobotRepository.class);
        ParcelRepository parcels = mock(ParcelRepository.class);
        SessionAuthInterceptor interceptor = new SessionAuthInterceptor(robots, parcels);
        UUID robotId = UUID.randomUUID();
        Robot robot = mock(Robot.class);
        when(robot.getFleet()).thenReturn(Fleet.builder().id(fleetId).build());
        when(robots.findById(robotId)).thenReturn(Optional.of(robot));
        Parcel parcel = mock(Parcel.class);
        when(parcel.getFleet()).thenReturn(Fleet.builder().id(fleetId).build());
        when(parcels.findById(10L)).thenReturn(Optional.of(parcel));
        Robot robotWithoutFleet = mock(Robot.class);
        when(robotWithoutFleet.getFleet()).thenReturn(null);
        UUID noFleetRobotId = UUID.randomUUID();
        when(robots.findById(noFleetRobotId)).thenReturn(Optional.of(robotWithoutFleet));
        Parcel parcelWithoutFleet = mock(Parcel.class);
        when(parcelWithoutFleet.getFleet()).thenReturn(null);
        when(parcels.findById(12L)).thenReturn(Optional.of(parcelWithoutFleet));
        AuthenticatedUser system = principal("SYSTEM_ADMIN", fleetId);

        check(interceptor, "GET", "/api/robots/" + robotId, system, true, 200);
        check(interceptor, "GET", "/api/robots/invalid", system, false, 404);
        check(interceptor, "GET", "/api/robots/" + UUID.randomUUID(), system, false, 404);
        check(interceptor, "GET", "/api/robots/" + noFleetRobotId, system, false, 404);
        check(interceptor, "GET", "/api/parcels/10", system, true, 200);
        check(interceptor, "GET", "/api/parcels/11", system, false, 404);
        check(interceptor, "GET", "/api/parcels/12", system, false, 404);
        check(interceptor, "GET", "/api/parcels/nope", system, true, 200);
        check(interceptor, "GET", "/api/robots/fleet/" + UUID.randomUUID(), system, false, 404);
    }

    @Test
    @Requirement("TG-9")
    void userScopedUrlsAndTenantMismatchAreCheckedBeforeRoleAuthorization() throws Exception {
        SessionAuthInterceptor interceptor = new SessionAuthInterceptor(mock(RobotRepository.class), mock(ParcelRepository.class));
        AuthenticatedUser user = principal("END_USER", fleetId);
        check(interceptor, "GET", "/api/parcels/user/" + user.id(), user, true, 200);
        check(interceptor, "GET", "/api/parcels/user/" + UUID.randomUUID(), user, false, 404);
        check(interceptor, "GET", "/api/robots/fleet/" + UUID.randomUUID(), user, false, 404);
        check(interceptor, "GET", "/api/robots/fleet/" + fleetId, user, false, 403);
        AuthenticatedUser globalSystem = principal("SYSTEM_ADMIN", null);
        check(interceptor, "GET", "/api/pricing/reports/" + fleetId, globalSystem, true, 200);
    }

    private AuthenticatedUser principal(String role, UUID tenant) {
        return new AuthenticatedUser(UUID.randomUUID(), "User", "user@test", role, tenant);
    }

    private MockHttpServletRequest request(String method, String path, AuthenticatedUser user) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod(method);
        request.setRequestURI(path);
        if (user != null) {
            MockHttpSession session = new MockHttpSession();
            session.setAttribute(AuthenticatedUser.SESSION_ATTRIBUTE, user);
            request.setSession(session);
        }
        return request;
    }

    private void check(SessionAuthInterceptor interceptor, String method, String path, AuthenticatedUser user,
                       boolean expected, int expectedStatus) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        boolean result = interceptor.preHandle(request(method, path, user), response, new Object());
        assertEquals(expected, result, method + " " + path);
        if (!expected) assertEquals(expectedStatus, response.getStatus(), method + " " + path);
    }
}
