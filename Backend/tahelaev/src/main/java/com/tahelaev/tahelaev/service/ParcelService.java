package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.dto.ParcelCreateRequestDto;
import com.tahelaev.tahelaev.dto.ParcelDto;
import com.tahelaev.tahelaev.dto.ParcelStatusUpdateDto;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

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
        throw new UnsupportedOperationException("Not implemented yet");
    }
}
