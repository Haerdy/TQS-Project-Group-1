package com.tahelaev.tahelaev.acceptance;

import com.tahelaev.tahelaev.CatalogueFixture;
import com.tahelaev.tahelaev.repository.MedicineRepository;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.InstancePricePolicy;
import com.tahelaev.tahelaev.domain.Item;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.PlatformManager;
import com.tahelaev.tahelaev.domain.PlatformPricePolicy;
import com.tahelaev.tahelaev.enums.Size;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.PlatformManagerRepository;
import com.tahelaev.tahelaev.service.PricingService;
import io.cucumber.java.en.And;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Glue for features/us07_price_preview.feature (US07, Jira TG-14).
 * Each scenario creates its own hospital with unique names, so no cleanup is needed.
 */
public class PricePreviewSteps {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MedicineRepository medicineRepository;
    @Autowired
    private PlatformManagerRepository platformManagerRepository;
    @Autowired
    private FleetRepository fleetRepository;
    @Autowired
    private ParcelRepository parcelRepository;
    @Autowired
    private PricingService pricingService;

    private float baseRate;
    private float refrigeratedRate;
    private float hospitalPercent;
    private Fleet fleet;
    private final List<String> cart = new ArrayList<>();
    private float distanceKm;
    private ResultActions preview;
    private Long orderId;

    @Given("my hospital charges {double} €\\/km base, {double} €\\/km refrigerated and a {double} % hospital fee")
    public void myHospitalCharges(double base, double refrigerated, double hospitalFee) {
        baseRate = (float) base;
        refrigeratedRate = (float) refrigerated;
        hospitalPercent = (float) hospitalFee;
    }

    @And("the platform fee is {double} %")
    public void thePlatformFeeIs(double platformFee) {
        String suffix = UUID.randomUUID().toString();

        PlatformManager manager = PlatformManager.builder()
                .name("Platform Admin").email("platform-" + suffix + "@test").password("secret").build();
        manager.setPlatformPricePolicy(PlatformPricePolicy.builder()
                .robotMonthlyFee(50f).refrigMonthlyFee(70f)
                .parcelPercentFee((float) platformFee).mileagePercentFee((float) platformFee)
                .platformManager(manager).build());
        manager = platformManagerRepository.save(manager);

        Fleet newFleet = Fleet.builder().fleetName("Hospital Alfa " + suffix).platformManager(manager).build();
        newFleet.setInstancePricePolicy(InstancePricePolicy.builder()
                .baseKmFee(baseRate).refrigeratedKmFee(refrigeratedRate).parcelPercentFee(hospitalPercent)
                .fleet(newFleet).build());
        fleet = fleetRepository.save(newFleet);
    }

    @Given("my cart is worth {double} € and the route is {double} km")
    public void myCartIsWorth(double value, double km) {
        cart.add(item("Medicines", value, false));
        distanceKm = (float) km;
    }

    @Given("my cart contains {string} and is worth {double} € and the route is {double} km")
    public void myCartContains(String name, double value, double km) {
        cart.add(item(name, value, true));
        distanceKm = (float) km;
    }

    @Given("my cart has an item worth {double} € and an item worth {double} € and the route is {double} km")
    public void myCartHasTwoItems(double first, double second, double km) {
        cart.add(item("Item worth " + first, first, false));
        cart.add(item("Item worth " + second, second, false));
        distanceKm = (float) km;
    }

    @Given("the catalogue sells {string} for {double} € and the route is {double} km")
    public void theCatalogueSells(String name, double value, double km) {
        CatalogueFixture.put(medicineRepository, name, value, 0.1, false);
        distanceKm = (float) km;
    }

    /** A tampered client sends its own price and cold-chain flag; the server must ignore both. */
    @When("I open the price preview claiming {string} costs {double} € and needs no refrigeration")
    public void iOpenThePreviewWithATamperedPrice(String name, double value) throws Exception {
        cart.add("""
                {"name": "%s", "value": %s, "iva": 0, "weight": 0.001, "isTempSensitive": false}
                """.formatted(name, value));
        iOpenThePricePreview();
    }

    @When("I open the price preview for {string}")
    public void iOpenThePreviewFor(String name) throws Exception {
        cart.add("""
                {"name": "%s"}
                """.formatted(name));
        distanceKm = 2f;
        preview = mockMvc.perform(post("/api/pricing/preview")
                .contentType(MediaType.APPLICATION_JSON)
                .content(previewJson()));
    }

    @Then("the preview is rejected with {string}")
    public void thePreviewIsRejectedWith(String message) throws Exception {
        preview.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(message));
    }

    @When("I open the price preview")
    public void iOpenThePricePreview() throws Exception {
        preview = mockMvc.perform(post("/api/pricing/preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(previewJson()))
                .andExpect(status().isOk());
    }

    @Then("I see medicines {double} €, transport {double} € at {double} €\\/km, hospital fee {double} € and platform fee {double} €")
    public void iSeeTheItemizedLines(double medicines, double transport, double rate, double hospitalFee,
                                     double platformFee) throws Exception {
        preview.andExpect(jsonPath("$.medicinesTotal").value(medicines))
                .andExpect(jsonPath("$.transportCost").value(transport))
                .andExpect(jsonPath("$.appliedKmRate").value(rate))
                .andExpect(jsonPath("$.hospitalFee").value(hospitalFee))
                .andExpect(jsonPath("$.platformFee").value(platformFee));
    }

    @Then("the total is {double} €")
    public void theTotalIs(double total) throws Exception {
        preview.andExpect(jsonPath("$.total").value(total));
    }

    @And("the preview says refrigerated transport is required")
    public void thePreviewSaysRefrigeratedTransportIsRequired() throws Exception {
        preview.andExpect(jsonPath("$.requiresRefrigeration").value(true));
    }

    @And("the preview shows a total of {double} €")
    public void thePreviewShowsATotalOf(double total) throws Exception {
        iOpenThePricePreview();
        theTotalIs(total);
    }

    @When("I remove the item worth {double} €")
    public void iRemoveTheItemWorth(double value) {
        String name = "Item worth " + value;
        cart.removeIf(item -> item.contains("\"" + name + "\""));
    }

    @Then("the preview is recalculated to a total of {double} €")
    public void thePreviewIsRecalculated(double total) throws Exception {
        thePreviewShowsATotalOf(total);
    }

    @Given("I confirmed an order worth {double} € with a {double} km route and a total of {double} €")
    public void iConfirmedAnOrder(double value, double km, double total) {
        Item medicines = Item.builder().name("Medicines").value((float) value).weight(0.3f).build();
        Parcel parcel = Parcel.builder()
                .trackingCode("TRK-" + UUID.randomUUID())
                .pickupCode("123456")
                .size(Size.M)
                .weight(0.3f)
                .pickupAddress("Main Pharmacy")
                .deliveryAddress("Rua das Flores 10, Aveiro")
                .fleet(fleet)
                .deliveryCost(pricingService.computeDeliveryCost(fleet, (float) km, List.of(medicines), false))
                .build();
        Parcel saved = parcelRepository.save(parcel);
        orderId = saved.getId();
        assertThat(saved.getDeliveryCost().getTotalAmount()).isEqualTo((float) total);
    }

    @When("the hospital later changes its base rate to {double} €\\/km")
    public void theHospitalChangesItsBaseRate(double newRate) {
        Fleet stored = fleetRepository.findById(fleet.getId()).orElseThrow();
        stored.getInstancePricePolicy().setBaseKmFee((float) newRate);
        fleetRepository.save(stored);
    }

    @Then("my order still shows a total of {double} €")
    public void myOrderStillShowsATotalOf(double total) {
        Parcel order = parcelRepository.findById(orderId).orElseThrow();
        assertThat(order.getDeliveryCost().getTotalAmount()).isEqualTo((float) total);
    }

    private String previewJson() {
        return """
                {"fleetId": "%s", "distanceKm": %s, "items": [%s]}
                """.formatted(fleet.getId(), distanceKm, String.join(",", cart));
    }

    /** Puts the medicine in the catalogue at this price and returns a cart line for it. */
    private String item(String name, double value, boolean tempSensitive) {
        CatalogueFixture.put(medicineRepository, name, value, 0.1, tempSensitive);
        return """
                {"name": "%s"}
                """.formatted(name);
    }
}
