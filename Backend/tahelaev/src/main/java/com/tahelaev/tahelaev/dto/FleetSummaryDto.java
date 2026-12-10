package com.tahelaev.tahelaev.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FleetSummaryDto {
    private long totalRobots;
    private long enRouteCount;
    private long idleCount;
    private long pausedCount;
    private long chargingCount;
    private long offlineCount;
}
