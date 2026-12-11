package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Location;
import com.tahelaev.tahelaev.domain.InstancePricePolicy;
import com.tahelaev.tahelaev.dto.FleetCreateRequestDto;
import com.tahelaev.tahelaev.dto.FleetDto;
import com.tahelaev.tahelaev.dto.InstancePricePolicyDto;
import com.tahelaev.tahelaev.domain.SystemAdmin;
import com.tahelaev.tahelaev.domain.PlatformManager;
import com.tahelaev.tahelaev.exception.ConflictException;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.PlatformManagerRepository;
import com.tahelaev.tahelaev.repository.InstancePricePolicyRepository;
import com.tahelaev.tahelaev.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Transactional
public class FleetService {
    private final FleetRepository fleetRepository;
    private final PlatformManagerRepository platformManagerRepository;
    private final InstancePricePolicyRepository policyRepository;
    private final PasswordEncoder passwordEncoder;
    private final UserRepository userRepository;

    @Transactional
    public FleetDto createFleet(FleetCreateRequestDto request) {
        String name = request.getFleetName().trim();
        String email = request.getSystemAdminEmail().trim().toLowerCase();
        if (fleetRepository.existsByFleetNameIgnoreCase(name)) throw new ConflictException("A hospital with this name already exists");
        if (userRepository.findByEmail(email).isPresent()) throw new ConflictException("Email already exists");
        PlatformManager platformManager = request.getPlatformManagerId() == null ? null
                : platformManagerRepository.findById(request.getPlatformManagerId()).orElse(null);
        SystemAdmin admin = SystemAdmin.builder().name(request.getSystemAdminName().trim()).email(email)
                .password(passwordEncoder.encode(request.getSystemAdminPassword())).build();
        Fleet fleet = Fleet.builder().fleetName(name)
                .pickupAddress(request.getPickupAddress().trim())
                .pickupLocation(request.getPickupLatitude() == null || request.getPickupLongitude() == null ? null
                        : new Location(request.getPickupLatitude(), request.getPickupLongitude()))
                .systemAdmin(admin).platformManager(platformManager).build();
        admin.setFleet(fleet);
        return toDto(fleetRepository.save(fleet));
    }

    public FleetDto getFleetById(UUID fleetId) {
        return toDto(fleetRepository.findById(fleetId).orElseThrow(() -> new ResourceNotFoundException("Hospital not found")));
    }

    public List<FleetDto> getAllFleets() {
        return fleetRepository.findAll().stream().map(this::toDto).toList();
    }

    public InstancePricePolicyDto updateInstancePricePolicy(UUID fleetId, InstancePricePolicyDto dto) {
        Fleet fleet = fleetRepository.findById(fleetId).orElseThrow(() -> new ResourceNotFoundException("Hospital not found"));
        InstancePricePolicy policy = policyRepository.findByFleetId(fleetId).orElseGet(() -> InstancePricePolicy.builder().fleet(fleet).build());
        policy.setBaseKmFee(dto.getBaseKmFee());
        policy.setRefrigeratedKmFee(dto.getRefrigeratedKmFee());
        policy.setParcelPercentFee(dto.getParcelPercentFee());
        return toPolicyDto(policyRepository.save(policy));
    }

    public FleetDto toDto(Fleet fleet) {
        return FleetDto.builder().id(fleet.getId()).fleetName(fleet.getFleetName())
                .pickupAddress(fleet.effectivePickupAddress())
                .pickupLatitude(fleet.getPickupLocation() == null ? null : fleet.getPickupLocation().getLatitude())
                .pickupLongitude(fleet.getPickupLocation() == null ? null : fleet.getPickupLocation().getLongitude())
                .noOfRobots(fleet.getNoOfRobots())
                .noOfActiveRobots(fleet.getNoOfActiveRobots())
                .systemAdminId(fleet.getSystemAdmin() == null ? null : fleet.getSystemAdmin().getId())
                .systemAdminEmail(fleet.getSystemAdmin() == null ? null : fleet.getSystemAdmin().getEmail())
                .platformManagerId(fleet.getPlatformManager() == null ? null : fleet.getPlatformManager().getId())
                .instancePricePolicy(fleet.getInstancePricePolicy() == null ? null : toPolicyDto(fleet.getInstancePricePolicy())).build();
    }

    private InstancePricePolicyDto toPolicyDto(InstancePricePolicy p) {
        return InstancePricePolicyDto.builder().id(p.getId()).fleetId(p.getFleet().getId()).baseKmFee(p.getBaseKmFee())
                .refrigeratedKmFee(p.getRefrigeratedKmFee()).parcelPercentFee(p.getParcelPercentFee()).build();
    }
}
