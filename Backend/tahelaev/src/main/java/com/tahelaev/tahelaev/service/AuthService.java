package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.EndUser;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.PlatformManager;
import com.tahelaev.tahelaev.domain.SystemAdmin;
import com.tahelaev.tahelaev.domain.User;
import com.tahelaev.tahelaev.dto.UserDto;
import com.tahelaev.tahelaev.exception.ForbiddenOperationException;
import com.tahelaev.tahelaev.exception.AuthenticationException;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import com.tahelaev.tahelaev.repository.UserRepository;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Objects;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuthService {
    public static final String USER_ID = "authenticatedUserId";
    public static final String ROLE = "authenticatedRole";
    public static final String FLEET_ID = "authenticatedFleetId";
    public static final String SUPPORT_FLEET_ID = "supportFleetId";
    public static final String INVALID_CREDENTIALS = "Invalid email or password";

    private final UserRepository userRepository;
    private final FleetRepository fleetRepository;
    private final RobotRepository robotRepository;

    public UserDto login(String email, String password, HttpSession session) {
        User user = userRepository.findByEmail(email.trim().toLowerCase())
                .filter(candidate -> Objects.equals(candidate.getPassword(), password))
                .orElseThrow(() -> new AuthenticationException(INVALID_CREDENTIALS));
        String role = roleOf(user);
        UUID fleetId = fleetOf(user);
        session.setAttribute(USER_ID, user.getId());
        session.setAttribute(ROLE, role);
        if (fleetId != null) session.setAttribute(FLEET_ID, fleetId);
        return toDto(user, role, fleetId);
    }

    public void logout(HttpSession session) {
        session.invalidate();
    }

    public UUID requireUser(HttpSession session) {
        Object id = session.getAttribute(USER_ID);
        if (!(id instanceof UUID)) throw new ForbiddenOperationException("Authentication required");
        return (UUID) id;
    }

    public String requireRole(HttpSession session, String... allowed) {
        requireUser(session);
        String role = (String) session.getAttribute(ROLE);
        for (String candidate : allowed) if (candidate.equals(role)) return role;
        throw new ForbiddenOperationException("Access denied");
    }

    public UUID permittedFleet(UUID requestedFleet, HttpSession session) {
        String role = requireRole(session, "SYSTEM_ADMIN", "PLATFORM_ADMIN");
        if ("SYSTEM_ADMIN".equals(role)) {
            UUID ownFleet = (UUID) session.getAttribute(FLEET_ID);
            if (!Objects.equals(ownFleet, requestedFleet)) throw new ResourceNotFoundException("Hospital not found");
        } else {
            UUID supportFleet = (UUID) session.getAttribute(SUPPORT_FLEET_ID);
            if (!Objects.equals(supportFleet, requestedFleet)) throw new ForbiddenOperationException("Open a hospital in support mode first");
        }
        return requestedFleet;
    }

    /** Read access for resources which an End User may view in their own hospital. */
    public UUID permittedReadFleet(UUID requestedFleet, HttpSession session) {
        String role = requireRole(session, "SYSTEM_ADMIN", "PLATFORM_ADMIN", "END_USER");
        if ("END_USER".equals(role)) {
            UUID ownFleet = (UUID) session.getAttribute(FLEET_ID);
            if (!Objects.equals(ownFleet, requestedFleet)) throw new ResourceNotFoundException("Order not found");
            return requestedFleet;
        }
        return permittedFleet(requestedFleet, session);
    }

    public void requireSystemAdminForRobot(UUID robotId, HttpSession session) {
        requireRole(session, "SYSTEM_ADMIN");
        UUID fleetId = robotRepository.findById(robotId)
                .map(robot -> robot.getFleet() == null ? null : robot.getFleet().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Robot not found"));
        permittedFleet(fleetId, session);
    }

    public void requireSystemAdminForFleet(UUID fleetId, HttpSession session) {
        if (!"SYSTEM_ADMIN".equals(requireRole(session, "SYSTEM_ADMIN"))) return;
        permittedFleet(fleetId, session);
    }

    public void openSupportMode(UUID fleetId, HttpSession session) {
        requireRole(session, "PLATFORM_ADMIN");
        fleetRepository.findById(fleetId).orElseThrow(() -> new ResourceNotFoundException("Hospital not found"));
        session.setAttribute(SUPPORT_FLEET_ID, fleetId);
    }

    private static String roleOf(User user) {
        if (user instanceof SystemAdmin) return "SYSTEM_ADMIN";
        if (user instanceof PlatformManager) return "PLATFORM_ADMIN";
        if (user instanceof EndUser) return "END_USER";
        return "USER";
    }

    private static UUID fleetOf(User user) {
        if (user instanceof SystemAdmin admin && admin.getFleet() != null) return admin.getFleet().getId();
        if (user instanceof EndUser endUser && endUser.getFleet() != null) return endUser.getFleet().getId();
        return null;
    }

    private static UserDto toDto(User user, String role, UUID fleetId) {
        return UserDto.builder().id(user.getId()).name(user.getName()).email(user.getEmail())
                .role(role).fleetId(fleetId)
                .address(user instanceof EndUser endUser ? endUser.getAddress() : null).build();
    }
}
