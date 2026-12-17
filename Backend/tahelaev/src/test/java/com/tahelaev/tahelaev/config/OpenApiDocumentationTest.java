package com.tahelaev.tahelaev.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "app.auth.enabled=true")
class OpenApiDocumentationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void openApiJsonSpecIsPublicAndDocumentsAllControllers() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("application/json"))
                .andExpect(jsonPath("$.info.title").value("TäheLaev REST API"))
                .andExpect(jsonPath("$.info.version").value("1.0.0"))
                .andExpect(jsonPath("$.components.securitySchemes.sessionCookie.type").value("apiKey"))
                .andExpect(jsonPath("$.components.securitySchemes.sessionCookie.in").value("cookie"))
                .andExpect(jsonPath("$.components.securitySchemes.sessionCookie.name").value("JSESSIONID"))
                .andExpect(jsonPath("$.tags[*].name", hasItem("Authentication")))
                .andExpect(jsonPath("$.tags[*].name", hasItem("Users")))
                .andExpect(jsonPath("$.tags[*].name", hasItem("Fleets")))
                .andExpect(jsonPath("$.tags[*].name", hasItem("Fleet Dashboard")))
                .andExpect(jsonPath("$.tags[*].name", hasItem("Robots")))
                .andExpect(jsonPath("$.tags[*].name", hasItem("Parcels")))
                .andExpect(jsonPath("$.tags[*].name", hasItem("Pricing & Reports")))
                .andExpect(jsonPath("$.tags[*].name", hasItem("Alerts")))
                .andExpect(jsonPath("$.tags[*].name", hasItem("Simulation")))
                .andExpect(jsonPath("$.paths", hasKey("/api/auth/login")))
                .andExpect(jsonPath("$.paths", hasKey("/api/auth/me")))
                .andExpect(jsonPath("$.paths", hasKey("/api/auth/logout")))
                .andExpect(jsonPath("$.paths", hasKey("/api/users/end-users")))
                .andExpect(jsonPath("$.paths", hasKey("/api/fleets")))
                .andExpect(jsonPath("$.paths", hasKey("/api/fleets/{fleetId}/dashboard")))
                .andExpect(jsonPath("$.paths", hasKey("/api/fleets/{fleetId}/dashboard/stream")))
                .andExpect(jsonPath("$.paths", hasKey("/api/robots")))
                .andExpect(jsonPath("$.paths", hasKey("/api/parcels")))
                .andExpect(jsonPath("$.paths", hasKey("/api/parcels/{id}/events")))
                .andExpect(jsonPath("$.paths", hasKey("/api/pricing/preview")))
                .andExpect(jsonPath("$.paths", hasKey("/api/pricing/reports")))
                .andExpect(jsonPath("$.paths", hasKey("/api/alerts/fleet/{fleetId}")))
                .andExpect(jsonPath("$.paths", hasKey("/api/simulation/status")))
                // Public endpoints explicitly declare empty security requirements
                .andExpect(jsonPath("$.paths['/api/auth/login'].post.security").isEmpty())
                .andExpect(jsonPath("$.paths['/api/users/end-users'].post.security").isEmpty())
                // Internal @RequestAttribute parameter is hidden from POST /api/parcels
                .andExpect(jsonPath("$.paths['/api/parcels'].post", not(hasKey("parameters"))));
    }

    @Test
    void openApiYamlSpecIsPubliclyAccessible() throws Exception {
        mockMvc.perform(get("/v3/api-docs.yaml"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("openapi:")));
    }

    @Test
    void swaggerUiIsPubliclyAccessible() throws Exception {
        mockMvc.perform(get("/swagger-ui.html"))
                .andExpect(status().is3xxRedirection());

        mockMvc.perform(get("/swagger-ui/index.html"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Swagger UI")));
    }
}
