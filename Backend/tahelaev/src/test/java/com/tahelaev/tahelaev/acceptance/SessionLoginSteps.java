package com.tahelaev.tahelaev.acceptance;

import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.service.UserService;
import io.cucumber.java.Before;
import io.cucumber.java.en.And;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import jakarta.servlet.http.Cookie;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * US02 — session-based login and logout. Every scenario uses its own hospital
 * and email suffix so the suite can be re-run against the same database.
 */
public class SessionLoginSteps {

    @Autowired private MockMvc mockMvc;
    @Autowired private FleetRepository fleetRepository;
    @Autowired private UserService userService;

    private Fleet fleet;
    private String suffix;
    private MockHttpSession session;
    private MvcResult lastResult;

    @Before("@US02")
    public void reset() {
        suffix = "-" + UUID.randomUUID();
        session = new MockHttpSession();
        lastResult = null;
    }

    @Given("an End User {string} exists at {string} with password {string} and address {string}")
    public void endUserExists(String email, String hospital, String password, String address) {
        fleet = fleetRepository.save(Fleet.builder().fleetName(hospital + suffix).build());
        userService.createEndUser("Maria Silva", withSuffix(email), password, address, fleet.getId());
    }

    @When("I log in as {string} with password {string}")
    public void iLogIn(String email, String password) throws Exception {
        session = new MockHttpSession();
        lastResult = mockMvc.perform(post("/api/auth/login")
                .session(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content(("""
                        {"email":"%s","password":"%s"}
                        """).formatted(withSuffix(email), password)))
                .andReturn();
        // AuthController invalidates the inbound session and mints a new one; grab it from the result.
        jakarta.servlet.http.HttpSession bound = lastResult.getRequest().getSession(false);
        if (bound instanceof MockHttpSession mock) session = mock;
    }

    @Given("I am logged in as {string}")
    public void iAmLoggedIn(String email) throws Exception {
        iLogIn(email, "password");
        assertThat(lastResult.getResponse().getStatus()).isEqualTo(200);
    }

    @When("I log out")
    public void iLogOut() throws Exception {
        lastResult = mockMvc.perform(post("/api/auth/logout").session(session)).andReturn();
        assertThat(lastResult.getResponse().getStatus()).isEqualTo(204);
        // Mimic a browser dropping the session cookie — the next request carries no session.
        session = new MockHttpSession();
    }

    @Then("the server answers 200 OK and the session knows I am {string} at {string}")
    public void sessionKnowsRole(String role, String hospital) throws Exception {
        assertThat(lastResult.getResponse().getStatus()).isEqualTo(200);
        String body = lastResult.getResponse().getContentAsString();
        assertThat(body).contains("\"role\":\"" + role + "\"")
                .contains("\"fleetId\":\"" + fleet.getId() + "\"")
                .contains("\"fleetName\":\"" + hospital + suffix + "\"");
    }

    @And("GET \\/api\\/auth\\/me returns my name, my fleet and my address {string}")
    public void meReturnsName(String address) throws Exception {
        MvcResult me = mockMvc.perform(get("/api/auth/me").session(session)).andReturn();
        assertThat(me.getResponse().getStatus()).isEqualTo(200);
        String body = me.getResponse().getContentAsString();
        assertThat(body).contains("Maria Silva")
                .contains("\"fleetId\":\"" + fleet.getId() + "\"")
                .contains("\"fleetName\":\"" + fleet.getFleetName() + "\"")
                .contains("\"address\":\"" + address + "\"");
    }

    @Then("the server answers 401 Unauthorized with message {string}")
    public void serverAnswers401WithMessage(String message) throws Exception {
        assertThat(lastResult.getResponse().getStatus()).isEqualTo(401);
        assertThat(lastResult.getResponse().getContentAsString()).contains(message);
    }

    @Then("GET \\/api\\/auth\\/me answers 401 Unauthorized")
    public void meAnswers401() throws Exception {
        MvcResult me = mockMvc.perform(get("/api/auth/me").session(session)).andReturn();
        assertThat(me.getResponse().getStatus()).isEqualTo(401);
    }

    private String withSuffix(String email) {
        int at = email.indexOf('@');
        if (at < 0) return email;
        return email.substring(0, at) + suffix + email.substring(at);
    }

    @SuppressWarnings("unused")
    private Cookie[] cookiesOf(MvcResult result) {
        return result.getResponse().getCookies();
    }
}
