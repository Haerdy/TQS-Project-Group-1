package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.dto.FleetCreateRequestDto;
import com.tahelaev.tahelaev.dto.FleetDto;
import com.tahelaev.tahelaev.dto.InstancePricePolicyDto;

import java.util.List;
import java.util.UUID;
import com.tahelaev.tahelaev.repository.FleetRepository;
import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;

@Service 
@RequiredArgsConstructor
public class FleetService {

    private final FleetRepository fleetRepository;

    public FleetDto createFleet(FleetCreateRequestDto request) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public FleetDto getFleetById(UUID fleetId) {
        return fleetRepository.findById(fleetId).map(this::toDto)
                .orElseThrow(() -> new com.tahelaev.tahelaev.exception.ResourceNotFoundException("Hospital not found"));
    }

    public List<FleetDto> getAllFleets() {
        return fleetRepository.findAll().stream().map(this::toDto).toList();
    }

    public InstancePricePolicyDto updateInstancePricePolicy(UUID fleetId, InstancePricePolicyDto dto) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public FleetDto toDto(Fleet fleet) {
        return FleetDto.builder().id(fleet.getId()).fleetName(fleet.getFleetName())
                .noOfRobots(fleet.getNoOfRobots()).noOfActiveRobots(fleet.getNoOfActiveRobots())
                .systemAdminId(fleet.getSystemAdmin() == null ? null : fleet.getSystemAdmin().getId())
                .systemAdminEmail(fleet.getSystemAdmin() == null ? null : fleet.getSystemAdmin().getEmail())
                .platformManagerId(fleet.getPlatformManager() == null ? null : fleet.getPlatformManager().getId())
                .build();
    }
}
