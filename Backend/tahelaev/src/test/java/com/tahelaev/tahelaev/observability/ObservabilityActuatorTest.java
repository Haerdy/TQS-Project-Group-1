package com.tahelaev.tahelaev.observability;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "app.auth.enabled=true",
        "management.prometheus.metrics.export.enabled=true"
})
class ObservabilityActuatorTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void actuatorHealthIsPublicAndReportsUpWithDatabaseComponent() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components.db.status").value("UP"));
    }

    @Test
    void actuatorPrometheusExposesJvmHttpAndDomainMetrics() throws Exception {
        // Generate at least one HTTP server request sample before scraping.
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());

        mockMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/plain"))
                .andExpect(content().string(containsString("jvm_memory_used_bytes")))
                .andExpect(content().string(containsString("http_server_requests_seconds")))
                .andExpect(content().string(containsString("tahelaev_fleets")))
                .andExpect(content().string(containsString("tahelaev_robots")))
                .andExpect(content().string(containsString("tahelaev_robots_active")))
                .andExpect(content().string(containsString("tahelaev_orders")))
                .andExpect(content().string(containsString("tahelaev_orders_by_status")))
                .andExpect(content().string(containsString("tahelaev_alerts_unacknowledged")))
                .andExpect(content().string(containsString("tahelaev_orders_submissions_total")))
                .andExpect(content().string(containsString("tahelaev_orders_status_transitions_total")));
    }

    @Test
    void actuatorMetricsListsCustomAndJvmMetrics() throws Exception {
        mockMvc.perform(get("/actuator/metrics"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.names", hasItem("jvm.memory.used")))
                .andExpect(jsonPath("$.names", hasItem("tahelaev.orders")))
                .andExpect(jsonPath("$.names", hasItem("tahelaev.orders.submissions")))
                .andExpect(jsonPath("$.names", hasItem("tahelaev.robots.active")));
    }

    @Test
    void unexposedSensitiveActuatorEndpointsReturnNotFound() throws Exception {
        mockMvc.perform(get("/actuator/env"))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/actuator/beans"))
                .andExpect(status().isNotFound());
    }
}
