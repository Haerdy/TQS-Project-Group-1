package com.tahelaev.tahelaev.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Embeddable
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DeliveryCost {

    @Builder.Default
    @Column(name = "distance_km")
    private Float distanceKm = 0.0f;

    @Builder.Default
    @Column(name = "applied_km_rate")
    private Float appliedKmRate = 0.0f;

    @Builder.Default
    @Column(name = "parcel_items_total")
    private Float parcelItemsTotal = 0.0f;

    @Builder.Default
    @Column(name = "transport_cost")
    private Float transportCost = 0.0f;

    @Builder.Default
    @Column(name = "hospital_percent")
    private Float hospitalPercent = 0.0f;

    @Builder.Default
    @Column(name = "hospital_fee_amount")
    private Float hospitalFeeAmount = 0.0f;

    @Builder.Default
    @Column(name = "platform_percent")
    private Float platformPercent = 0.0f;

    @Builder.Default
    @Column(name = "platform_fee_amount")
    private Float platformFeeAmount = 0.0f;

    @Builder.Default
    @Column(name = "platform_robot_monthly_fee")
    private Float platformRobotMonthlyFee = 0.0f;

    @Builder.Default
    @Column(name = "total_amount")
    private Float totalAmount = 0.0f;
}