package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.dto.FleetCreateRequestDto;
import com.tahelaev.tahelaev.dto.FleetDto;
import com.tahelaev.tahelaev.dto.InstancePricePolicyDto;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

@Service 
public class FleetService {

    public FleetDto createFleet(FleetCreateRequestDto request) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public FleetDto getFleetById(UUID fleetId) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public List<FleetDto> getAllFleets() {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public InstancePricePolicyDto updateInstancePricePolicy(UUID fleetId, InstancePricePolicyDto dto) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public FleetDto toDto(Fleet fleet) {
        throw new UnsupportedOperationException("Not implemented yet");
    }
}
