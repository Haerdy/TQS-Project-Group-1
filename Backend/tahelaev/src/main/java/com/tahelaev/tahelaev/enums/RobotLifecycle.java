package com.tahelaev.tahelaev.enums;

import java.util.Collections;
import java.util.List;

public enum RobotLifecycle {
    REGISTERED,
    ACTIVE,
    OUT_OF_SERVICE,
    RETIRED;

    /**
     * Returns the valid next lifecycle states from the current state according to BR6.
     */
    public List<RobotLifecycle> getAllowedNextStates() {
        return switch (this) {
            case REGISTERED -> List.of(ACTIVE, RETIRED);
            case ACTIVE -> List.of(OUT_OF_SERVICE, RETIRED);
            case OUT_OF_SERVICE -> List.of(ACTIVE, RETIRED);
            case RETIRED -> Collections.emptyList();
        };
    }

    /**
     * Checks whether transitioning from this state to {@code target} is allowed by BR6.
     */
    public boolean canTransitionTo(RobotLifecycle target) {
        return target != null && getAllowedNextStates().contains(target);
    }
}
