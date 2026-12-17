package com.tahelaev.e2e.support;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import io.cucumber.java.After;
import io.cucumber.java.AfterAll;
import io.cucumber.java.Before;
import io.cucumber.java.BeforeAll;
import io.cucumber.java.Scenario;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Browser lifecycle for the Cucumber run. @UsePlaywright is a JUnit Jupiter extension and Cucumber calls the
 * steps, not Jupiter (Lab 5), so the hooks do the same job: one browser for the run, and a new BrowserContext
 * per scenario so that no cookies or local storage (the signed-in persona) leak between scenarios.
 * Step classes reach the page through the static accessors: Cucumber creates them anew for every scenario.
 * <p>
 * Every order takes a robot as soon as it is placed (US09), so the hooks also give back what a scenario used: the
 * demo patients' orders that were not open before the scenario are finished after it, which frees their robots,
 * and the robots the scenarios registered are put away for the next ones to reuse.
 */
public final class World {

    private static Playwright playwright;
    private static Browser browser;
    private static BackDoor backDoor;
    private static BrowserContext context;
    private static Page page;

    /** The patients whose orders the scenarios place, and their orders that were already open (the seed's). */
    private static final List<Persona> PATIENTS = List.of(Persona.MARIA_SILVA, Persona.ANA_PEREIRA);
    private final Map<Persona, Set<Long>> openBefore = new EnumMap<>(Persona.class);

    @BeforeAll
    public static void launchBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions()
                .setHeadless(E2eConfig.HEADLESS)
                .setSlowMo(E2eConfig.SLOW_MO));
        backDoor = new BackDoor(playwright, E2eConfig.BASE_URL);
    }

    @AfterAll
    public static void closeBrowser() {
        if (playwright != null) {
            playwright.close();
        }
    }

    @Before(order = 0)
    public void rememberOpenOrders() {
        PATIENTS.forEach(patient -> openBefore.put(patient, backDoor.openOrders(patient).keySet()));
    }

    /**
     * Runs after the page is closed (Cucumber runs @After hooks from the highest order down). The orders are
     * finished first, so that the robots the scenario used carry none when they are put away.
     */
    @After(order = 0)
    public void giveBackWhatTheScenarioUsed() {
        openBefore.forEach(backDoor::finishOpenOrders);
        for (Persona.Hospital hospital : Persona.Hospital.values()) {
            backDoor.putAwayTestRobots(hospital);
        }
    }

    @Before(order = 1)
    public void openPage() {
        context = browser.newContext(new Browser.NewContextOptions().setBaseURL(E2eConfig.BASE_URL));
        page = context.newPage();
    }

    @After(order = 1)
    public void closePage(Scenario scenario) {
        if (scenario.isFailed() && page != null) {
            scenario.attach(page.screenshot(new Page.ScreenshotOptions().setFullPage(true)), "image/png",
                    "page when the scenario failed");
        }
        if (context != null) {
            context.close();
        }
    }

    public static Page page() {
        return page;
    }

    public static BackDoor backDoor() {
        return backDoor;
    }
}
