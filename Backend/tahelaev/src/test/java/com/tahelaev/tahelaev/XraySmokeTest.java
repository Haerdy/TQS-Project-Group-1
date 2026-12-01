package com.tahelaev.tahelaev; // Ajusta ao teu package base

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class XraySmokeTest {

    @Test
    @DisplayName("Smoke test to verify Xray CI integration")
    void verifyXrayIntegrationPasses() {
        assertTrue(true, "Xray smoke test must always pass");
    }
}