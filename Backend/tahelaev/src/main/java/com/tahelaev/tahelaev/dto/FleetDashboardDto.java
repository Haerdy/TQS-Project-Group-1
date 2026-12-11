package com.tahelaev.tahelaev.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FleetDashboardDto {
    private UUID fleetId;
    private String fleetName;
    private FleetSummaryDto summary;
    private List<RobotDto> robots;
    private List<ActiveOrderDto> activeOrders;
    private List<AlertDto> activeAlerts;
    private LocalDateTime generatedAt;
}
