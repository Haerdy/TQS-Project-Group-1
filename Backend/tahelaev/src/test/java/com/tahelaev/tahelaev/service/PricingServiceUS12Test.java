package com.tahelaev.tahelaev.service;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import org.mockito.Spy;
import com.tahelaev.tahelaev.geo.RoutePlanner;
import com.tahelaev.tahelaev.domain.DeliveryCost;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.PlatformManager;
import com.tahelaev.tahelaev.domain.PlatformPricePolicy;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.dto.MonthlyRevenueReportDto;
import com.tahelaev.tahelaev.dto.PlatformFeeUpdateDto;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.exception.BusinessRuleViolationException;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.PlatformPricePolicyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PricingServiceUS12Test {

    @Mock
    private FleetRepository fleetRepository;
    @Mock
    private ParcelRepository parcelRepository;
    @Mock
    private PlatformPricePolicyRepository platformPricePolicyRepository;

    /** Geocoding off: the route distance comes from the request, as in the other tests. */
    @Spy
    private RoutePlanner routePlanner = RoutePlanner.withoutGeocoding();

    @InjectMocks
    private PricingService pricingService;

    private UUID fleetId;
    private UUID managerId;
    private Fleet fleet;
    private PlatformPricePolicy policy;

    @BeforeEach
    void setUp() {
        fleetId = UUID.randomUUID();
        managerId = UUID.randomUUID();
        PlatformManager manager = PlatformManager.builder().id(managerId).name("Platform Admin").build();
        policy = PlatformPricePolicy.builder().id(UUID.randomUUID()).robotMonthlyFee(50f).refrigMonthlyFee(70f)
                .mileagePercentFee(10f).parcelPercentFee(10f).platformManager(manager).build();
        manager.setPlatformPricePolicy(policy);
        fleet = Fleet.builder().id(fleetId).fleetName("Hospital Alfa").platformManager(manager).build();
    }

    @Test
    @Requirement("TG-19")
    void report_countsOnlyDeliveredOrdersInMonth_andUsesDistinctRobots() {
        Standard robot1 = robot("R-01");
        Standard robot2 = robot("R-02");
        Parcel delivered1 = parcel(ParcelStatus.DELIVERED, LocalDateTime.of(2026, 11, 5, 10, 0), robot1, 100f, 50f);
        Parcel delivered2 = parcel(ParcelStatus.DELIVERED, LocalDateTime.of(2026, 11, 8, 10, 0), robot1, 158f, 50f);
        Parcel delivered3 = parcel(ParcelStatus.DELIVERED, LocalDateTime.of(2026, 11, 9, 10, 0), robot2, 0f, 0f);
        Parcel cancelled = parcel(ParcelStatus.CANCELLED, LocalDateTime.of(2026, 11, 10, 10, 0), robot("R-03"), 999f, 50f);
        Parcel outsideMonth = parcel(ParcelStatus.DELIVERED, LocalDateTime.of(2026, 12, 1, 0, 0), robot("R-04"), 999f, 50f);

        when(fleetRepository.findById(fleetId)).thenReturn(Optional.of(fleet));
        when(parcelRepository.findByFleetIdAndStatus(fleetId, ParcelStatus.DELIVERED))
                .thenReturn(List.of(delivered1, delivered2, delivered3, outsideMonth));

        MonthlyRevenueReportDto report = pricingService.generateMonthlyReport(fleetId, 2026, 11);

        assertThat(report.getRobotsUsed()).isEqualTo(2);
        assertThat(report.getDeliveries()).isEqualTo(3);
        assertThat(report.getRobotFees()).isEqualTo(100f);
        assertThat(report.getPlatformPercentageRevenue()).isEqualTo(258f);
        assertThat(report.getTotalAmount()).isEqualTo(358f);
        assertThat(cancelled.getStatus()).isEqualTo(ParcelStatus.CANCELLED);
    }

    @Test
    @Requirement("TG-19")
    void report_usesCurrentRobotFeeWhenLegacyOrderHasNoSnapshot() {
        Standard robot = robot("R-01");
        Parcel delivered = parcel(ParcelStatus.DELIVERED, LocalDateTime.of(2026, 11, 5, 10, 0), robot, 10f, 0f);
        when(fleetRepository.findById(fleetId)).thenReturn(Optional.of(fleet));
        when(parcelRepository.findByFleetIdAndStatus(fleetId, ParcelStatus.DELIVERED)).thenReturn(List.of(delivered));

        MonthlyRevenueReportDto report = pricingService.generateMonthlyReport(fleetId, 2026, 11);

        assertThat(report.getRobotFees()).isEqualTo(50f);
    }

    @Test
    @Requirement("TG-19")
    void updateFees_changesRobotAndBothPercentageComponents() {
        when(platformPricePolicyRepository.findByPlatformManagerId(managerId)).thenReturn(Optional.of(policy));
        when(platformPricePolicyRepository.save(policy)).thenReturn(policy);

        pricingService.updatePlatformFees(PlatformFeeUpdateDto.builder().platformManagerId(managerId)
                .robotMonthlyFee(50f).platformPercentage(5f).build());

        assertThat(policy.getRobotMonthlyFee()).isEqualTo(50f);
        assertThat(policy.getRefrigMonthlyFee()).isEqualTo(50f);
        assertThat(policy.getMileagePercentFee()).isEqualTo(5f);
        assertThat(policy.getParcelPercentFee()).isEqualTo(5f);
        verify(platformPricePolicyRepository).save(policy);
    }

    @Test
    @Requirement("TG-19")
    void updateFees_requiresManagerAndExistingPolicy() {
        PlatformFeeUpdateDto withoutManager = PlatformFeeUpdateDto.builder().robotMonthlyFee(50f).platformPercentage(5f).build();
        assertThatThrownBy(() -> pricingService.updatePlatformFees(withoutManager))
                .isInstanceOf(BusinessRuleViolationException.class);

        when(platformPricePolicyRepository.findByPlatformManagerId(managerId)).thenReturn(Optional.empty());
        PlatformFeeUpdateDto request = PlatformFeeUpdateDto.builder().platformManagerId(managerId)
                .robotMonthlyFee(50f).platformPercentage(5f).build();
        assertThatThrownBy(() -> pricingService.updatePlatformFees(request))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @Requirement("TG-19")
    void report_andComparisonHandleMissingHospitalAndAllHospitals() {
        when(fleetRepository.findById(fleetId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> pricingService.generateMonthlyReport(fleetId, 2026, 11))
                .isInstanceOf(ResourceNotFoundException.class);

        when(fleetRepository.findAll()).thenReturn(List.of(fleet));
        when(fleetRepository.findById(fleetId)).thenReturn(Optional.of(fleet));
        when(parcelRepository.findByFleetIdAndStatus(fleetId, ParcelStatus.DELIVERED)).thenReturn(List.of());
        assertThat(pricingService.getMonthlyReports(2026, 11)).singleElement()
                .extracting(MonthlyRevenueReportDto::getFleetName).isEqualTo("Hospital Alfa");
    }

    private static Standard robot(String name) {
        return Standard.builder().id(UUID.randomUUID()).name(name).build();
    }

    private static Parcel parcel(ParcelStatus status, LocalDateTime createdAt, Standard robot,
                                 float platformFee, float robotFee) {
        return Parcel.builder().status(status).createdAt(createdAt).robot(robot)
                .deliveryCost(DeliveryCost.builder().platformFeeAmount(platformFee)
                        .platformRobotMonthlyFee(robotFee).build()).build();
    }
}
