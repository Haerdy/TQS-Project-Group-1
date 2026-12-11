package com.tahelaev.tahelaev.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SimulationStatusDto {
    private boolean running;
    private long seed;
    private long currentTick;
    private long tickIntervalMs;
    private double malfunctionProbabilityPerTick;
    private int activeRoutes;
    private List<MalfunctionEventDto> malfunctionEvents;
}
