package com.tahelaev.tahelaev.controller;

import com.tahelaev.tahelaev.auth.AuthenticatedUser;
import com.tahelaev.tahelaev.dto.LoginRequest;
import com.tahelaev.tahelaev.service.AuthService;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuthControllerTest {
    private final AuthService authService = mock(AuthService.class);
    private final AuthController controller = new AuthController(authService);

    @Test
    void loginInvalidatesOldSessionAndCreatesAuthenticatedSession() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpSession oldSession = new MockHttpSession();
        request.setSession(oldSession);
        AuthenticatedUser user = new AuthenticatedUser(UUID.randomUUID(), "A", "a@x.test", "END_USER", null);
        // The controller passes the newly-created session to the service; capture it directly.
        when(authService.login(eq("a@x.test"), eq("pw"), any(HttpSession.class))).thenAnswer(invocation -> {
            HttpSession session = invocation.getArgument(2);
            session.setAttribute(AuthenticatedUser.SESSION_ATTRIBUTE, user);
            return user;
        });

        var response = controller.login(new LoginRequest("a@x.test", "pw"), request);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(user, response.getBody());
        assertTrue(oldSession.isInvalid());
        assertEquals(user, request.getSession(false).getAttribute(AuthenticatedUser.SESSION_ATTRIBUTE));
    }

    @Test
    void meReturnsUnauthorizedWithoutSessionOrPrincipal() {
        assertEquals(HttpStatus.UNAUTHORIZED, controller.me(new MockHttpServletRequest()).getStatusCode());
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(new MockHttpSession());
        assertEquals(HttpStatus.UNAUTHORIZED, controller.me(request).getStatusCode());
    }

    @Test
    void meReturnsCurrentPrincipal() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpSession session = new MockHttpSession();
        AuthenticatedUser user = new AuthenticatedUser(UUID.randomUUID(), "A", "a@x.test", "SYSTEM_ADMIN", UUID.randomUUID());
        session.setAttribute(AuthenticatedUser.SESSION_ATTRIBUTE, user);
        request.setSession(session);

        var response = controller.me(request);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertSame(user, response.getBody());
    }

    @Test
    void logoutInvalidatesExistingSessionAndIsIdempotentWithoutOne() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpSession session = new MockHttpSession();
        request.setSession(session);
        assertEquals(HttpStatus.NO_CONTENT, controller.logout(request).getStatusCode());
        assertTrue(session.isInvalid());
        assertEquals(HttpStatus.NO_CONTENT, controller.logout(new MockHttpServletRequest()).getStatusCode());
    }
}
