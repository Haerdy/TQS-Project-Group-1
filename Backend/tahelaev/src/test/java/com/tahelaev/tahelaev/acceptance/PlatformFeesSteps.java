package com.tahelaev.tahelaev.acceptance;

import com.tahelaev.tahelaev.domain.DeliveryCost;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.InstancePricePolicy;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.PlatformManager;
import com.tahelaev.tahelaev.domain.PlatformPricePolicy;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.enums.Size;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.PlatformManagerRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import io.cucumber.java.en.And;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

public class PlatformFeesSteps {

    @Autowired private MockMvc mockMvc;
    @Autowired private PlatformManagerRepository platformManagerRepository;
    @Autowired private FleetRepository fleetRepository;
    @Autowired private ParcelRepository parcelRepository;
    @Autowired private RobotRepository robotRepository;

    private PlatformManager manager;
    private Fleet fleet;
    private ResultActions response;
    private final List<UUID> robots = new ArrayList<>();

    @Given("a platform fee policy exists for a hospital")
    public void aPlatformFeePolicyExists() {
        String suffix = UUID.randomUUID().toString();
        manager = PlatformManager.builder().name("Platform Admin").email("us12-" + suffix + "@test")
                .password("secret").build();
        manager.setPlatformPricePolicy(PlatformPricePolicy.builder().robotMonthlyFee(50f).refrigMonthlyFee(50f)
                .mileagePercentFee(10f).parcelPercentFee(10f).platformManager(manager).build());
        manager = platformManagerRepository.save(manager);
        fleet = Fleet.builder().fleetName("Hospital Alfa " + suffix).platformManager(manager).build();
        fleet.setInstancePricePolicy(InstancePricePolicy.builder().baseKmFee(1.5f).refrigeratedKmFee(2f)
                .parcelPercentFee(10f).fleet(fleet).build());
        fleet = fleetRepository.save(fleet);
    }

    @When("I set the platform percentage to {double} percent")
    public void setPlatformPercentage(double value) throws Exception {
        response = mockMvc.perform(put("/api/pricing/platform-fees")
                .header("X-User-Role", "PLATFORM_ADMIN")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"platformManagerId\":\"%s\",\"robotMonthlyFee\":50,\"platformPercentage\":%s}"
                        .formatted(manager.getId(), value)));
    }

    @Then("the platform fee change is rejected")
    public void feeChangeRejected() throws Exception {
        response.andExpect(status().isBadRequest());
    }

    @Then("the platform fee change is accepted")
    public void feeChangeAccepted() throws Exception {
        response.andExpect(status().isOk());
    }

    @And("the hospital has three delivered November orders with platform fees 100, 100 and 58 euros")
    public void deliveredOrders() {
        for (int i = 0; i < 3; i++) {
            Standard robot = robotRepository.save(robot("R-0" + (i + 1)));
            robots.add(robot.getId());
            parcelRepository.save(parcel(ParcelStatus.DELIVERED, LocalDateTime.of(2026, 11, 5 + i, 10, 0), robot,
                    i == 2 ? 58f : 100f));
        }
    }

    @And("the hospital has one cancelled and one failed November order")
    public void excludedOrders() {
        parcelRepository.save(parcel(ParcelStatus.CANCELLED, LocalDateTime.of(2026, 11, 20, 10, 0), null, 999f));
        parcelRepository.save(parcel(ParcelStatus.FAILED, LocalDateTime.of(2026, 11, 21, 10, 0), null, 999f));
    }

    @When("I open the November 2026 report for the hospital")
    public void openReport() throws Exception {
        response = mockMvc.perform(get("/api/pricing/reports/{id}", fleet.getId()).param("year", "2026")
                .param("month", "11").header("X-User-Role", "PLATFORM_ADMIN"));
    }

    @Then("the report shows 3 robots used and 3 deliveries")
    public void reportCounts() throws Exception {
        response.andExpect(status().isOk()).andExpect(jsonPath("$.robotsUsed").value(3))
                .andExpect(jsonPath("$.deliveries").value(3));
    }

    @And("the report shows robot fees 150 euros, platform revenue 258 euros and total 408 euros")
    public void reportTotals() throws Exception {
        response.andExpect(jsonPath("$.robotFees").value(150.0))
                .andExpect(jsonPath("$.platformPercentageRevenue").value(258.0))
                .andExpect(jsonPath("$.totalAmount").value(408.0));
    }

    @When("a System Admin requests the November 2026 revenue report")
    public void systemAdminRequestsReport() throws Exception {
        response = mockMvc.perform(get("/api/pricing/reports/{id}", fleet.getId()).param("year", "2026")
                .param("month", "11").header("X-User-Role", "SYSTEM_ADMIN"));
    }

    @Then("the revenue request is forbidden")
    public void revenueRequestForbidden() throws Exception {
        response.andExpect(status().isForbidden());
    }

    private Standard robot(String name) {
        return Standard.builder().name(name).status(RobotStatus.IDLE).lifecycle(RobotLifecycle.ACTIVE)
                .battery(100f).mileageKm(0f).maxSpeedKm(20f).maxWeight(10f).curWeight(0f)
                .cargoSpaceLiters(40d).fleet(fleet).build();
    }

    private Parcel parcel(ParcelStatus status, LocalDateTime createdAt, Standard robot, float platformFee) {
        return Parcel.builder().trackingCode("TRK-" + UUID.randomUUID()).pickupCode("123456").size(Size.M)
                .weight(1f).pickupAddress("Hospital Pharmacy").deliveryAddress("Hospital Ward")
                .status(status).createdAt(createdAt).fleet(fleet).robot(robot)
                .deliveryCost(DeliveryCost.builder().platformFeeAmount(platformFee)
                        .platformRobotMonthlyFee(50f).build()).build();
    }
}
