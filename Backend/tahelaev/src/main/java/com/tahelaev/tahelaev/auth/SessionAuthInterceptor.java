package com.tahelaev.tahelaev.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import lombok.RequiredArgsConstructor;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.UUID;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.auth.enabled", havingValue = "true", matchIfMissing = true)
public class SessionAuthInterceptor implements HandlerInterceptor {
    private final RobotRepository robotRepository;
    private final ParcelRepository parcelRepository;
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        String path = request.getRequestURI();
        if (!path.startsWith("/api/") || path.startsWith("/api/auth/")) return true;
        // Public end-user registration: a visitor must be able to POST without a session.
        if (HttpMethod.POST.matches(request.getMethod()) && path.equals("/api/users/end-users")) return true;
        Object value = request.getSession(false) == null ? null
                : request.getSession(false).getAttribute(AuthenticatedUser.SESSION_ATTRIBUTE);
        if (!(value instanceof AuthenticatedUser user)) {
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
            return false;
        }
        if (!sameTenant(user, path)) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return false;
        }
        if (!allowed(user, request.getMethod(), path)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return false;
        }
        request.setAttribute(AuthenticatedUser.SESSION_ATTRIBUTE, user);
        return true;
    }

    private boolean sameTenant(AuthenticatedUser user, String path) {
        if ("PLATFORM_ADMIN".equals(user.role())) return true;
        if (user.fleetId() == null) return true;
        String fleetId = segmentAfter(path, "/fleet/");
        if (fleetId != null) return user.fleetId().toString().equalsIgnoreCase(fleetId);
        if (path.matches("/api/fleets/[^/]+(?:/.*)?")) return user.fleetId().toString().equalsIgnoreCase(path.split("/")[3]);
        String reportFleetId = segmentAfter(path, "/reports/");
        if (path.startsWith("/api/pricing/reports/") && reportFleetId != null)
            return user.fleetId().toString().equalsIgnoreCase(reportFleetId);
        if (path.startsWith("/api/robots/") && !path.startsWith("/api/robots/fleet/")) {
            String robotId = segmentAfter(path, "/robots/");
            try {
                return robotRepository.findById(UUID.fromString(robotId))
                        .map(robot -> robot.getFleet() != null && user.fleetId().equals(robot.getFleet().getId()))
                        .orElse(false);
            } catch (IllegalArgumentException ex) { return false; }
        }
        if (path.matches("/api/parcels/\\d+(?:/.*)?")) {
            String parcelId = path.split("/")[3];
            try {
                return parcelRepository.findById(Long.valueOf(parcelId))
                        .map(parcel -> parcel.getFleet() != null && user.fleetId().equals(parcel.getFleet().getId()))
                        .orElse(false);
            } catch (NumberFormatException ex) { return false; }
        }
        if ("END_USER".equals(user.role())) {
            String userId = segmentAfter(path, "/user/");
            if (userId != null) return user.id().toString().equalsIgnoreCase(userId);
        }
        return true;
    }

    private String segmentAfter(String path, String marker) {
        int start = path.indexOf(marker);
        if (start < 0) return null;
        start += marker.length();
        int end = path.indexOf('/', start);
        return end < 0 ? path.substring(start) : path.substring(start, end);
    }

    private boolean allowed(AuthenticatedUser user, String method, String path) {
        String role = user.role();
        boolean get = HttpMethod.GET.matches(method);
        if (path.equals("/api/fleets")) return "PLATFORM_ADMIN".equals(role) && (get || HttpMethod.POST.matches(method));
        if (path.startsWith("/api/fleets/")) {
            boolean ownFleetRead = "SYSTEM_ADMIN".equals(role) && get && !path.contains("pricing-policy");
            return ownFleetRead || "PLATFORM_ADMIN".equals(role);
        }
        if (path.startsWith("/api/robots")) return "SYSTEM_ADMIN".equals(role) || ("PLATFORM_ADMIN".equals(role) && get);
        if (path.startsWith("/api/alerts")) return "SYSTEM_ADMIN".equals(role);
        // The medicine catalogue is read-only reference data for every signed-in role.
        if (path.equals("/api/medicines")) return get;
        if (path.startsWith("/api/pricing")) {
            if (path.equals("/api/pricing/reports")) return "PLATFORM_ADMIN".equals(role);
            if (path.startsWith("/api/pricing/reports/")) return get && ("PLATFORM_ADMIN".equals(role) || "SYSTEM_ADMIN".equals(role));
            if (path.equals("/api/pricing/platform-fees")) return "PLATFORM_ADMIN".equals(role);
            return "SYSTEM_ADMIN".equals(role) || "END_USER".equals(role);
        }
        if (path.startsWith("/api/users")) {
            // Admins may look up any user; an End User may only read their own record.
            if ("PLATFORM_ADMIN".equals(role) || "SYSTEM_ADMIN".equals(role)) return get;
            if ("END_USER".equals(role) && get) {
                String tail = path.substring("/api/users".length());
                if (tail.isEmpty() || tail.equals("/")) return false;
                String idSegment = tail.startsWith("/") ? tail.substring(1) : tail;
                int slash = idSegment.indexOf('/');
                if (slash >= 0) idSegment = idSegment.substring(0, slash);
                return user.id().toString().equalsIgnoreCase(idSegment);
            }
            return false;
        }
        if (path.startsWith("/api/simulation")) {
            // The simulator is an operator tool: only hospital System Admins and the Platform Admin.
            return "SYSTEM_ADMIN".equals(role) || "PLATFORM_ADMIN".equals(role);
        }
        if (path.startsWith("/api/parcels")) {
            if (path.contains("/fleet/")) return ("SYSTEM_ADMIN".equals(role) || "PLATFORM_ADMIN".equals(role)) && get;
            if (path.contains("/user/")) return "END_USER".equals(role) && get;
            if (path.contains("/track/")) return "END_USER".equals(role) && get;
            if (path.matches("/api/parcels/\\d+(?:/events)?")) return ("END_USER".equals(role) || "SYSTEM_ADMIN".equals(role) || "PLATFORM_ADMIN".equals(role)) && get;
            if (path.matches("/api/parcels/\\d+/cancel")) return "END_USER".equals(role) && HttpMethod.POST.matches(method);
            if (HttpMethod.POST.matches(method) && path.equals("/api/parcels")) return "END_USER".equals(role);
            return "SYSTEM_ADMIN".equals(role);
        }
        return false;
    }
}
