package com.tahelaev.tahelaev.auth;

import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;

import static org.mockito.Mockito.mock;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SessionAuthInterceptorTest {
    private final SessionAuthInterceptor interceptor = new SessionAuthInterceptor(mock(RobotRepository.class), mock(ParcelRepository.class));
    private final UUID hospitalA = UUID.randomUUID();
    private final UUID hospitalB = UUID.randomUUID();

    @Test
    void unauthenticatedApiRequestIsRejected() throws Exception {
        MockHttpServletRequest request = request("GET", "/api/robots/fleet/" + hospitalA);
        MockHttpServletResponse response = new MockHttpServletResponse();
        assertFalse(interceptor.preHandle(request, response, new Object()));
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
    }

    @Test
    void systemAdminCannotReadAnotherHospitalsRobots() throws Exception {
        MockHttpServletRequest request = authenticated("GET", "/api/robots/fleet/" + hospitalB,
                new AuthenticatedUser(UUID.randomUUID(), "Admin", "admin@test", "SYSTEM_ADMIN", hospitalA));
        MockHttpServletResponse response = new MockHttpServletResponse();
        assertFalse(interceptor.preHandle(request, response, new Object()));
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
    }

    @Test
    void platformAdminCanReadSupportDataButCannotMutateIt() throws Exception {
        AuthenticatedUser platform = new AuthenticatedUser(UUID.randomUUID(), "Platform", "platform@test", "PLATFORM_ADMIN", null);
        MockHttpServletResponse readResponse = new MockHttpServletResponse();
        assertTrue(interceptor.preHandle(authenticated("GET", "/api/robots/fleet/" + hospitalB, platform), readResponse, new Object()));
        MockHttpServletResponse writeResponse = new MockHttpServletResponse();
        assertFalse(interceptor.preHandle(authenticated("POST", "/api/robots/fleet/" + hospitalB, platform), writeResponse, new Object()));
        assertEquals(HttpServletResponse.SC_FORBIDDEN, writeResponse.getStatus());
    }

    @Test
    void nonPlatformUserCannotOnboardHospitals() throws Exception {
        MockHttpServletRequest request = authenticated("POST", "/api/fleets",
                new AuthenticatedUser(UUID.randomUUID(), "Admin", "admin@test", "SYSTEM_ADMIN", hospitalA));
        MockHttpServletResponse response = new MockHttpServletResponse();
        assertFalse(interceptor.preHandle(request, response, new Object()));
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
    }

    private MockHttpServletRequest request(String method, String path) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod(method);
        request.setRequestURI(path);
        return request;
    }

    private MockHttpServletRequest authenticated(String method, String path, AuthenticatedUser user) {
        MockHttpServletRequest request = request(method, path);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(AuthenticatedUser.SESSION_ATTRIBUTE, user);
        request.setSession(session);
        return request;
    }
}
