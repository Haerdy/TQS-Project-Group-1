package com.tahelaev.tahelaev.acceptance;

import com.tahelaev.tahelaev.domain.EndUser;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.PlatformManager;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.domain.Standard;
import com.tahelaev.tahelaev.domain.SystemAdmin;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.repository.EndUserRepository;
import com.tahelaev.tahelaev.repository.FleetRepository;
import com.tahelaev.tahelaev.repository.PlatformManagerRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import com.tahelaev.tahelaev.repository.SystemAdminRepository;
import com.tahelaev.tahelaev.service.AuthService;
import io.cucumber.java.en.And;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

public class AuthenticationAndTenantIsolationSteps {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private SystemAdminRepository systemAdminRepository;
    @Autowired
    private PlatformManagerRepository platformManagerRepository;
    @Autowired
    private EndUserRepository endUserRepository;
    @Autowired
    private FleetRepository fleetRepository;
    @Autowired
    private RobotRepository robotRepository;

    private String email;
    private String password;
    private Fleet fleet;
    private Fleet betaFleet;
    private Robot betaRobot;
    private MockHttpSession session;
    private ResultActions response;

    @Given("a System Admin account {string} exists for {string}")
    public void systemAdminAccountExists(String accountEmail, String hospital) {
        email = accountEmail;
        password = "correct-password";
        fleet = fleetRepository.findByFleetName(hospital).orElseGet(() -> {
            SystemAdmin admin = SystemAdmin.builder()
                    .name("System Admin")
                    .email(accountEmail)
                    .password(password)
                    .build();
            Fleet created = fleetRepository.save(Fleet.builder()
                    .fleetName(hospital)
                    .systemAdmin(admin)
                    .build());
            admin.setFleet(created);
            return created;
        });
    }

    @When("I log in with the correct password")
    @And("I am logged in with the correct password")
    public void loginWithCorrectPassword() throws Exception {
        login(password);
    }

    @When("I log in with a wrong password")
    public void loginWithWrongPassword() throws Exception {
        login("wrong-password");
    }

    @Then("the login succeeds for the System Admin of {string}")
    public void loginSucceeds(String hospital) throws Exception {
        response.andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("SYSTEM_ADMIN"))
                .andExpect(jsonPath("$.fleetId").value(fleet.getId().toString()));
        assertThat(hospital).isEqualTo(fleet.getFleetName());
    }

    @Then("the login is rejected with {string}")
    public void loginIsRejected(String message) throws Exception {
        response.andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value(message));
    }

    @When("I log out")
    public void logout() throws Exception {
        mockMvc.perform(post("/api/auth/logout").session(session))
                .andExpect(status().isNoContent());
    }

    @Then("requesting the fleet page is forbidden")
    public void requestingFleetPageIsForbidden() throws Exception {
        mockMvc.perform(get("/api/robots/fleet/{fleetId}", fleet.getId()).session(session))
                .andExpect(status().isForbidden());
    }

    @Given("the US02 Alfa and Beta fleets have robots")
    public void alfaAndBetaHaveRobots() {
        String suffix = UUID.randomUUID().toString();
        Fleet alfa = createSystemAdminFleet("Hospital Alfa API", "alfa-api-" + suffix + "@test");
        betaFleet = createSystemAdminFleet("Hospital Beta API " + suffix, "beta-api-" + suffix + "@test");
        robotRepository.save(robot("ALFA-R-01", alfa));
        betaRobot = robotRepository.save(robot("BETA-R-07", betaFleet));
        fleet = alfa;
    }

    @And("I am logged in as the System Admin of {string}")
    public void loggedInAsSystemAdmin(String hospital) throws Exception {
        assertThat(fleet.getFleetName()).isEqualTo(hospital);
        SystemAdmin admin = systemAdminRepository.findByFleetId(fleet.getId()).orElseThrow();
        email = admin.getEmail();
        password = admin.getPassword();
        login(password);
        response.andExpect(status().isOk());
    }

    @When("I request a Beta robot by id")
    public void requestBetaRobotById() throws Exception {
        response = mockMvc.perform(get("/api/robots/{robotId}", betaRobot.getId()).session(session));
    }

    @Then("the response status is {int}")
    public void responseStatusIs(int expectedStatus) throws Exception {
        response.andExpect(status().is(expectedStatus));
    }

    @Given("an End User account exists for {string}")
    public void endUserAccountExists(String hospital) {
        fleet = fleetRepository.findByFleetName(hospital)
                .orElseGet(() -> fleetRepository.save(Fleet.builder().fleetName(hospital).build()));
        EndUser endUser = endUserRepository.save(EndUser.builder()
                .name("End User")
                .email("end-user-" + UUID.randomUUID() + "@test")
                .password("password")
                .fleet(fleet)
                .build());
        email = endUser.getEmail();
        password = endUser.getPassword();
    }

    @And("I am logged in as that End User")
    public void loggedInAsEndUser() throws Exception {
        login(password);
        response.andExpect(status().isOk());
    }

    @When("I request the fleet management page for {string}")
    public void requestFleetManagementPage(String hospital) throws Exception {
        assertThat(fleet.getFleetName()).isEqualTo(hospital);
        response = mockMvc.perform(get("/api/robots/fleet/{fleetId}", fleet.getId()).session(session));
    }

    @Given("a Platform Admin and a support hospital exist")
    public void platformAdminAndSupportHospitalExist() {
        String suffix = UUID.randomUUID().toString();
        PlatformManager platformAdmin = platformManagerRepository.save(PlatformManager.builder()
                .name("Platform Admin")
                .email("platform-support-" + suffix + "@test")
                .password("password")
                .build());
        fleet = fleetRepository.save(Fleet.builder()
                .fleetName("Hospital Support " + suffix)
                .platformManager(platformAdmin)
                .build());
        robotRepository.save(robot("SUPPORT-R-01", fleet));
        email = platformAdmin.getEmail();
        password = platformAdmin.getPassword();
    }

    @When("the Platform Admin opens the support hospital")
    public void platformAdminOpensSupportHospital() throws Exception {
        login(password);
        response.andExpect(status().isOk());
        mockMvc.perform(post("/api/auth/support/{fleetId}", fleet.getId()).session(session))
                .andExpect(status().isNoContent());
    }

    @Then("the support hospital robots are visible")
    public void supportHospitalRobotsAreVisible() throws Exception {
        mockMvc.perform(get("/api/robots/fleet/{fleetId}", fleet.getId()).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("SUPPORT-R-01"));
    }

    @And("creating a robot in support mode is forbidden")
    public void creatingRobotInSupportModeIsForbidden() throws Exception {
        mockMvc.perform(post("/api/robots")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"SUPPORT-R-02\",\"fleetId\":\"%s\",\"robotType\":\"STANDARD\",\"maxWeight\":10}".formatted(fleet.getId())))
                .andExpect(status().isForbidden());
    }

    private void login(String loginPassword) throws Exception {
        ResultActions loginResponse = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, loginPassword)));
        MvcResult result = loginResponse.andReturn();
        response = loginResponse;
        session = (MockHttpSession) result.getRequest().getSession(false);
    }

    private Fleet createSystemAdminFleet(String hospital, String adminEmail) {
        SystemAdmin admin = SystemAdmin.builder()
                .name("System Admin")
                .email(adminEmail)
                .password("password")
                .build();
        Fleet created = fleetRepository.save(Fleet.builder().fleetName(hospital).systemAdmin(admin).build());
        admin.setFleet(created);
        return created;
    }

    private static Robot robot(String name, Fleet fleet) {
        return Standard.builder()
                .name(name)
                .maxWeight(10f)
                .maxSpeedKm(20f)
                .cargoSpaceLiters(40d)
                .lifecycle(RobotLifecycle.ACTIVE)
                .fleet(fleet)
                .build();
    }
}
