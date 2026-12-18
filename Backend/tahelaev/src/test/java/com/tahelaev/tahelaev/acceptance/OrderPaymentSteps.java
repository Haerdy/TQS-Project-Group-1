package com.tahelaev.tahelaev.acceptance;

import com.jayway.jsonpath.JsonPath;
import com.tahelaev.tahelaev.CatalogueFixture;
import com.tahelaev.tahelaev.domain.EndUser;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.InstancePricePolicy;
import com.tahelaev.tahelaev.domain.PlatformManager;
import com.tahelaev.tahelaev.domain.PlatformPricePolicy;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.repository.EndUserRepository;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.MedicineRepository;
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

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Glue for features/us06_order_payment.feature (payment sandbox).
 * Each scenario creates its own hospital, so no cleanup is needed.
 */
public class OrderPaymentSteps {

    private static final String USER_HEADER = "X-User-Id";
    private static final String MEDICINE = "Paracetamol 500 mg (paid)";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private MedicineRepository medicineRepository;
    @Autowired
    private PlatformManagerRepository platformManagerRepository;
    @Autowired
    private FleetRepository fleetRepository;
    @Autowired
    private EndUserRepository endUserRepository;
    @Autowired
    private ParcelRepository parcelRepository;
    @Autowired
    private RobotRepository robotRepository;

    private Fleet fleet;
    private EndUser me;
    private ResultActions response;
    private long paidOrderId;

    @Given("I am an End User of {string} ready to pay for an order")
    public void iAmAnEndUserReadyToPay(String hospital) {
        String suffix = UUID.randomUUID().toString();
        PlatformManager manager = PlatformManager.builder()
                .name("Platform Admin").email("platform-" + suffix + "@test").password("secret").build();
        manager.setPlatformPricePolicy(PlatformPricePolicy.builder()
                .robotMonthlyFee(50f).refrigMonthlyFee(70f).parcelPercentFee(5f).mileagePercentFee(5f)
                .platformManager(manager).build());
        manager = platformManagerRepository.save(manager);
        Fleet newFleet = Fleet.builder().fleetName(hospital + " " + suffix).platformManager(manager).build();
        newFleet.setInstancePricePolicy(InstancePricePolicy.builder()
                .baseKmFee(1.50f).refrigeratedKmFee(2.00f).parcelPercentFee(10f).fleet(newFleet).build());
        fleet = fleetRepository.save(newFleet);
        me = endUserRepository.save(EndUser.builder()
                .name("End User").email("user-" + suffix + "@test").password("secret").fleet(fleet).build());
        // Active, so the order passes BR3/BR4; charging, so dispatch leaves it CREATED and it can be cancelled.
        robotRepository.save(Standard.builder()
                .name("R-01").maxWeight(10f).maxSpeedKm(6f).cargoSpaceLiters(20.0)
                .lifecycle(RobotLifecycle.ACTIVE).status(RobotStatus.CHARGING).fleet(fleet).build());
        CatalogueFixture.put(medicineRepository, MEDICINE, 3.5, 0.1, false);
    }

    @When("I confirm the order paying with card {string}")
    public void iConfirmTheOrderPayingWithCard(String card) throws Exception {
        placeOrder("""
                , "payment": {"cardNumber": "%s", "expiryMonth": 12, "expiryYear": 2099, "cvc": "123"}"""
                .formatted(card));
    }

    @When("I confirm the order without payment details")
    public void iConfirmTheOrderWithoutPaymentDetails() throws Exception {
        placeOrder("");
    }

    @Then("the order is created and paid with the card ending in {string}")
    public void theOrderIsCreatedAndPaid(String last4) throws Exception {
        response.andExpect(status().isCreated())
                .andExpect(jsonPath("$.payment.status").value("PAID"))
                .andExpect(jsonPath("$.payment.cardLast4").value(last4))
                .andExpect(jsonPath("$.payment.reference", startsWith("sbx_")))
                .andExpect(jsonPath("$.payment.paidAt", notNullValue()));
    }

    @And("the amount paid is the order's frozen total")
    public void theAmountPaidIsTheFrozenTotal() throws Exception {
        String body = response.andReturn().getResponse().getContentAsString();
        Number paid = JsonPath.read(body, "$.payment.amount");
        Number total = JsonPath.read(body, "$.deliveryCost.totalAmount");
        assertThat(paid.doubleValue()).isPositive().isEqualTo(total.doubleValue());
    }

    @Then("the payment is declined with {string}")
    public void thePaymentIsDeclinedWith(String message) throws Exception {
        response.andExpect(status().isPaymentRequired()).andExpect(jsonPath("$.message").value(message));
    }

    @Then("the payment is rejected with {string}")
    public void thePaymentIsRejectedWith(String message) throws Exception {
        response.andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value(message));
    }

    @And("I have no orders")
    public void iHaveNoOrders() {
        assertThat(parcelRepository.findByEndUserIdOrderByCreatedAtDesc(me.getId())).isEmpty();
    }

    @Given("I paid for an order with card {string}")
    public void iPaidForAnOrderWithCard(String card) throws Exception {
        iConfirmTheOrderPayingWithCard(card);
        String body = response.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        paidOrderId = ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    @When("I cancel the paid order")
    public void iCancelThePaidOrder() throws Exception {
        response = mockMvc.perform(post("/api/parcels/{id}/cancel", paidOrderId).header(USER_HEADER, me.getId()));
    }

    @Then("the payment is refunded in full")
    public void thePaymentIsRefundedInFull() throws Exception {
        response.andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.payment.status").value("REFUNDED"))
                .andExpect(jsonPath("$.payment.refundedAt", notNullValue()));
    }

    private void placeOrder(String paymentField) throws Exception {
        response = mockMvc.perform(post("/api/parcels")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"endUserId": "%s", "fleetId": "%s", "deliveryAddress": "Rua das Flores 10, Aveiro",
                         "distanceKm": 2, "isUrgent": false, "items": [{"name": "%s", "quantity": 1}]%s}
                        """.formatted(me.getId(), fleet.getId(), MEDICINE, paymentField)));
    }
}
