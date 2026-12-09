package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.DeliveryCost;
import com.tahelaev.tahelaev.domain.Item;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.dto.DeliveryCostDto;
import com.tahelaev.tahelaev.dto.ItemDto;
import com.tahelaev.tahelaev.dto.ParcelCreateRequestDto;
import com.tahelaev.tahelaev.dto.ParcelDto;
import com.tahelaev.tahelaev.dto.ParcelStatusUpdateDto;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
public class ParcelService {

    public ParcelDto createParcel(ParcelCreateRequestDto request) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public ParcelDto cancelParcel(Long parcelId) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public ParcelDto updateStatus(Long parcelId, ParcelStatusUpdateDto request) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    /**
     * Centralized status transition hook so order status history and live updates stay consistent.
     */
    public Parcel changeStatus(Parcel parcel, ParcelStatus newStatus) {
        parcel.setStatus(newStatus);
        return parcel;
    }

    public ParcelDto getParcelById(Long parcelId) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public ParcelDto getParcelByTrackingCode(String trackingCode) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public List<ParcelDto> getParcelsByFleet(UUID fleetId) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public List<ParcelDto> getParcelsByEndUser(UUID endUserId) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public ParcelDto toDto(Parcel parcel) {
        return ParcelDto.builder()
                .id(parcel.getId())
                .trackingCode(parcel.getTrackingCode())
                .pickupCode(parcel.getPickupCode())
                .size(parcel.getSize())
                .weight(parcel.getWeight())
                .needsRefrigeration(parcel.isNeedsRefrigeration())
                .storageTemperature(parcel.getStorageTemperature())
                .deliveryAddress(parcel.getDeliveryAddress())
                .status(parcel.getStatus())
                .createdAt(parcel.getCreatedAt())
                .pickupDeadline(parcel.getPickupDeadline())
                .pickupAddress(parcel.getPickupAddress())
                .isUrgent(parcel.isUrgent())
                .failureReason(parcel.getFailureReason())
                .deliveryCost(toDeliveryCostDto(parcel.getDeliveryCost()))
                .endUserId(parcel.getEndUser() != null ? parcel.getEndUser().getId() : null)
                .robotId(parcel.getRobot() != null ? parcel.getRobot().getId() : null)
                .fleetId(parcel.getFleet() != null ? parcel.getFleet().getId() : null)
                .items(parcel.getItems() != null
                        ? parcel.getItems().stream().map(this::toItemDto).toList()
                        : List.of())
                .build();
    }

    private DeliveryCostDto toDeliveryCostDto(DeliveryCost cost) {
        if (cost == null) {
            return null;
        }
        return DeliveryCostDto.builder()
                .distanceKm(cost.getDistanceKm())
                .appliedKmRate(cost.getAppliedKmRate())
                .parcelItemsTotal(cost.getParcelItemsTotal())
                .transportCost(cost.getTransportCost())
                .hospitalPercent(cost.getHospitalPercent())
                .hospitalFeeAmount(cost.getHospitalFeeAmount())
                .platformPercent(cost.getPlatformPercent())
                .platformFeeAmount(cost.getPlatformFeeAmount())
                .totalAmount(cost.getTotalAmount())
                .build();
    }

    private ItemDto toItemDto(Item item) {
        return ItemDto.builder()
                .id(item.getId())
                .name(item.getName())
                .value(item.getValue())
                .iva(item.getIva())
                .weight(item.getWeight())
                .isTempSensitive(item.isTempSensitive())
                .temp(item.getTemp())
                .build();
    }
}
