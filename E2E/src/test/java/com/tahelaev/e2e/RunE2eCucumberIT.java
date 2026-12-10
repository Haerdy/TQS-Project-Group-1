package com.tahelaev.e2e;

import org.junit.platform.suite.api.ConfigurationParameter;
import org.junit.platform.suite.api.IncludeEngines;
import org.junit.platform.suite.api.SelectPackages;
import org.junit.platform.suite.api.Suite;

import static io.cucumber.junit.platform.engine.Constants.GLUE_PROPERTY_NAME;
import static io.cucumber.junit.platform.engine.Constants.PLUGIN_PROPERTY_NAME;

/**
 * End-to-end suite: drives the web UI of a running TäheLaev stack with Playwright.
 * An *IT class, so Failsafe runs it with ./mvnw verify and never on a plain ./mvnw test.
 */
@Suite
@IncludeEngines("cucumber")
@SelectPackages("features")
@ConfigurationParameter(key = GLUE_PROPERTY_NAME, value = "com.tahelaev.e2e")
@ConfigurationParameter(key = PLUGIN_PROPERTY_NAME,
        value = "pretty, junit:target/cucumber-e2e.xml, html:target/cucumber-e2e.html")
public class RunE2eCucumberIT {
}
