package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.DeliveryCost;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Item;
import com.tahelaev.tahelaev.dto.MonthlyRevenueReportDto;
import com.tahelaev.tahelaev.dto.PricePreviewRequestDto;
import com.tahelaev.tahelaev.dto.PricePreviewResponseDto;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

@Service 
public class PricingService {

    public PricePreviewResponseDto calculatePricePreview(PricePreviewRequestDto request) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public DeliveryCost computeDeliveryCost(Fleet fleet, float distanceKm, List<Item> items, boolean needsRefrigeration) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public MonthlyRevenueReportDto generateMonthlyReport(UUID fleetId, int year, int month) {
        throw new UnsupportedOperationException("Not implemented yet");
    }
}
