package com.tahelaev.tahelaev.acceptance;

import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.repository.EndUserRepository;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.UserRepository;
import com.tahelaev.tahelaev.service.UserService;
import io.cucumber.java.Before;
import io.cucumber.java.en.And;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * US01 — End User registration. Shares the single @CucumberContextConfiguration
 * in CucumberSpringConfiguration. Each scenario sets up its own hospital with a
 * unique suffix so the acceptance suite stays isolated.
 */
public class EndUserRegistrationSteps {

    @Autowired private MockMvc mockMvc;
    @Autowired private FleetRepository fleetRepository;
    @Autowired private EndUserRepository endUserRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private UserService userService;

    private Fleet fleet;
    private String suffix;
    private MvcResult lastResult;

    @Before("@US01")
    public void reset() {
        suffix = "-" + UUID.randomUUID();
        fleet = null;
        lastResult = null;
    }

    @Given("a hospital {string} is on the platform")
    public void aHospitalIsOnThePlatform(String name) {
        fleet = fleetRepository.save(Fleet.builder().fleetName(name + suffix).build());
    }

    @Given("an End User already exists with email {string}")
    public void anEndUserAlreadyExistsWithEmail(String email) {
        String unique = withSuffix(email);
        userService.createEndUser("Pre-existing", unique, "password", "Somewhere", fleet.getId());
    }

    @When("I register as {string} with email {string} and address {string} for {string}")
    public void iRegister(String name, String email, String address, String hospital) throws Exception {
        assertThat(fleet.getFleetName()).isEqualTo(hospital + suffix);
        lastResult = mockMvc.perform(post("/api/users/end-users")
                .contentType(MediaType.APPLICATION_JSON)
                .content(("""
                        {"name":"%s","email":"%s","address":"%s","fleetId":"%s","password":"password"}
                        """).formatted(name, withSuffix(email), address, fleet.getId())))
                .andReturn();
    }

    @When("an unauthenticated visitor POSTs the registration form for {string} at {string}")
    public void anUnauthenticatedVisitorPosts(String email, String hospital) throws Exception {
        iRegister("Visitor", email, "Somewhere", hospital);
    }

    @Then("the account is created with role {string} and tied to {string}")
    public void theAccountIsCreated(String role, String hospital) throws Exception {
        assertThat(lastResult.getResponse().getStatus()).isEqualTo(201);
        assertThat(lastResult.getResponse().getContentAsString())
                .contains("\"role\":\"" + role + "\"")
                .contains("\"fleetId\":\"" + fleet.getId() + "\"");
    }

    @And("I can log in as {string}")
    public void iCanLogIn(String email) throws Exception {
        mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(("""
                        {"email":"%s","password":"password"}
                        """).formatted(withSuffix(email))))
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isEqualTo(200));
    }

    @Then("the registration is rejected with {string}")
    public void theRegistrationIsRejected(String message) throws Exception {
        assertThat(lastResult.getResponse().getStatus()).isEqualTo(409);
        assertThat(lastResult.getResponse().getContentAsString()).contains(message);
    }

    @Then("the server answers 201 Created")
    public void serverAnswers201() {
        assertThat(lastResult.getResponse().getStatus()).isEqualTo(201);
    }

    // The email suffix keeps scenarios isolated when the suite is re-run against the same database.
    private String withSuffix(String email) {
        int at = email.indexOf('@');
        return email.substring(0, at) + suffix + email.substring(at);
    }
}
