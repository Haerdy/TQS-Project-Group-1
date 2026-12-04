package com.tahelaev.tahelaev; 

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertTrue;

class XraySmokeTest {

    @Test
    @Requirement("TG-21") 
    void verifyXrayIntegrationPasses() {
        assertTrue(true);
    }
}