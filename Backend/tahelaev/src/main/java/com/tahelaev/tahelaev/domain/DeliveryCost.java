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

    // Columns may be NULL in older rows: the getters read them as 0 so callers never unbox a null.

    public float getDistanceKm() {
        return distanceKm != null ? distanceKm : 0.0f;
    }

    public float getAppliedKmRate() {
        return appliedKmRate != null ? appliedKmRate : 0.0f;
    }

    public float getParcelItemsTotal() {
        return parcelItemsTotal != null ? parcelItemsTotal : 0.0f;
    }

    public float getTransportCost() {
        return transportCost != null ? transportCost : 0.0f;
    }

    public float getHospitalPercent() {
        return hospitalPercent != null ? hospitalPercent : 0.0f;
    }

    public float getHospitalFeeAmount() {
        return hospitalFeeAmount != null ? hospitalFeeAmount : 0.0f;
    }

    public float getPlatformPercent() {
        return platformPercent != null ? platformPercent : 0.0f;
    }

    public float getPlatformFeeAmount() {
        return platformFeeAmount != null ? platformFeeAmount : 0.0f;
    }

    public float getPlatformRobotMonthlyFee() {
        return platformRobotMonthlyFee != null ? platformRobotMonthlyFee : 0.0f;
    }

    public float getTotalAmount() {
        return totalAmount != null ? totalAmount : 0.0f;
    }
}
