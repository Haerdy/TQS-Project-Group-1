package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.Alert;
import com.tahelaev.tahelaev.dto.AlertDto;
import com.tahelaev.tahelaev.enums.AlertType;


import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

@Service 
public class AlertService {

    public Alert createAlert(UUID fleetId, UUID robotId, AlertType type, String message, float value) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public List<AlertDto> getAlertsByFleet(UUID fleetId, Boolean unacknowledgedOnly) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public AlertDto acknowledgeAlert(UUID alertId, UUID systemAdminId) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public AlertDto toDto(Alert alert) {
        throw new UnsupportedOperationException("Not implemented yet");
    }
}
