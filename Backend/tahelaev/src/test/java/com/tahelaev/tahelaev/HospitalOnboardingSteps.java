package com.tahelaev.tahelaev;

import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.HospitalRepository;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import io.cucumber.java.Before;
import io.cucumber.java.en.And;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.cucumber.spring.CucumberContextConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@CucumberContextConfiguration
@SpringBootTest(classes = TahelaevApplication.class)
@AutoConfigureMockMvc
public class HospitalOnboardingSteps {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JsonMapper jsonMapper;
    @Autowired
    private HospitalRepository hospitalRepository;
    @Autowired
    private FleetRepository fleetRepository;
    @Autowired
    private ParcelRepository parcelRepository;
    @Autowired
    private AuthenticationManager authenticationManager;

    private MvcResult lastResponse;
    private String adminRole;
    private Authentication loggedInAdmin;

    @Before
    public void clearDatabase() {
        parcelRepository.deleteAll();
        fleetRepository.deleteAll();
        hospitalRepository.deleteAll();
        adminRole = null;
        loggedInAdmin = null;
    }

    @Given("I am logged in as a Platform Admin")
    public void loggedInAsPlatformAdmin() {
        adminRole = "PLATFORM_ADMIN";
    }

    @Given("I am logged in as a System Admin")
    public void loggedInAsSystemAdmin() {
        adminRole = "SYSTEM_ADMIN";
    }

    @Given("the hospital {string} already exists")
    public void hospitalAlreadyExists(String hospitalName) throws Exception {
        loggedInAsPlatformAdmin();
        createHospital(hospitalName, "admin@alfa.test");
        assertEquals(201, lastResponse.getResponse().getStatus());
    }

    @When("I create hospital {string} with System Admin {string}")
    public void createHospital(String hospitalName, String adminEmail) throws Exception {
        String request = jsonMapper.writeValueAsString(Map.of(
                "hospitalName", hospitalName,
                "systemAdminEmail", adminEmail,
                "systemAdminName", "Hospital Admin",
                "systemAdminPassword", "temporary-password"));
        lastResponse = mockMvc.perform(post("/api/platform/hospitals")
                        .with(SecurityMockMvcRequestPostProcessors.user("platform")
                                .roles(adminRole == null ? "PLATFORM_ADMIN" : adminRole))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andReturn();
    }

    @When("I request the hospital onboarding page")
    public void requestHospitalOnboardingPage() throws Exception {
        lastResponse = mockMvc.perform(get("/api/platform/hospitals")
                        .with(SecurityMockMvcRequestPostProcessors.user("system-admin").roles(adminRole)))
                .andReturn();
    }

    @Then("the hospital {string} exists with status {string}")
    public void hospitalExistsWithStatus(String hospitalName, String status) throws Exception {
        assertEquals(201, lastResponse.getResponse().getStatus());
        lastResponse = mockMvc.perform(get("/api/platform/hospitals")
                        .with(SecurityMockMvcRequestPostProcessors.user("platform").roles("PLATFORM_ADMIN")))
                .andReturn();
        assertEquals(200, lastResponse.getResponse().getStatus());
        JsonNode hospitals = jsonMapper.readTree(lastResponse.getResponse().getContentAsString());
        boolean listedAsActive = false;
        for (JsonNode hospital : hospitals) {
            if (hospitalName.equals(hospital.get("name").stringValue())
                    && status.equals(hospital.get("status").stringValue())) {
                listedAsActive = true;
                break;
            }
        }
        assertTrue(listedAsActive, "Hospital was not listed with the expected status");
    }

    @And("System Admin {string} belongs to {string}")
    public void systemAdminBelongsToHospital(String email, String hospitalName) {
        assertTrue(hospitalRepository.findAll().stream()
                .anyMatch(hospital -> hospital.getName().equals(hospitalName)
                        && hospital.getSystemAdmin().getEmail().equals(email)));
    }

    @Then("no hospital is created by the request")
    public void noHospitalIsCreatedByTheRequest() {
        assertEquals(1, hospitalRepository.count());
    }

    @And("I see the error {string}")
    public void seeError(String message) throws Exception {
        assertEquals(409, lastResponse.getResponse().getStatus());
        JsonNode response = jsonMapper.readTree(lastResponse.getResponse().getContentAsString());
        assertEquals(message, response.get("error").stringValue());
    }

    @When("System Admin {string} logs in with password {string}")
    public void systemAdminLogsIn(String email, String password) {
        loggedInAdmin = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(email, password));
    }

    @Then("their fleet list and order list are empty")
    public void fleetAndOrderListsAreEmpty() {
        assertNotNull(loggedInAdmin);
        assertTrue(loggedInAdmin.isAuthenticated());
        assertEquals(0, fleetRepository.count());
        assertEquals(0, parcelRepository.count());
    }

    @Then("access is denied with status {int}")
    public void accessIsDeniedWithStatus(int status) {
        assertEquals(status, lastResponse.getResponse().getStatus());
    }

}
