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
public class SimulationTickResultDto {
    private long tickNumber;
    private List<RobotDto> robots;
    private List<MalfunctionEventDto> newMalfunctions;
}
