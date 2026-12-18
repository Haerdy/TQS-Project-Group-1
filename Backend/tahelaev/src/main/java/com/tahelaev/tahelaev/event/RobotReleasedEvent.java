package com.tahelaev.tahelaev.event;

import java.util.UUID;

/** Published when an order frees its robot, so the hospital's waiting orders can take it (US09, BR11). */
public record RobotReleasedEvent(UUID fleetId) {
}
