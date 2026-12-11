package com.tahelaev.tahelaev.controller;

import com.tahelaev.tahelaev.repository.MedicineRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The default catalogue is seeded on start-up and served to the New order page (US06). */
@SpringBootTest
@AutoConfigureMockMvc
class MedicineCatalogueIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private MedicineRepository medicineRepository;

    @Test
    void defaultCatalogueIsSeededAndListed() throws Exception {
        assertThat(medicineRepository.findByName("Insulina Glargina 100 UI/ml"))
                .hasValueSatisfying(m -> assertThat(m.isTempSensitive()).isTrue());

        mockMvc.perform(get("/api/medicines"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].name", hasItem("Paracetamol 500 mg (20 comp)")));
    }
}
