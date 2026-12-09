package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.Parcel;
import org.springframework.stereotype.Service;

import java.util.UUID;

import org.springframework.stereotype.Service;

@Service 
public class DispatchService {

    public boolean dispatchOrder(Parcel parcel) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public void processWaitingOrders(UUID fleetId) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public void handleRobotMalfunction(UUID robotId, String reason) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public void recallRobot(UUID robotId, String reason) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public void manualReassign(Long parcelId, UUID newRobotId, String note) {
        throw new UnsupportedOperationException("Not implemented yet");
    }
}
