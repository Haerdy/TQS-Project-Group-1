package com.tahelaev.e2e.support;

import com.microsoft.playwright.APIRequestContext;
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

/**
 * Browser lifecycle for the Cucumber run. @UsePlaywright is a JUnit Jupiter extension and Cucumber calls the
 * steps, not Jupiter (Lab 5), so the hooks do the same job: one browser for the run, and a new BrowserContext
 * per scenario so that no cookies or local storage (the signed-in persona) leak between scenarios.
 * Step classes reach the page through the static accessors: Cucumber creates them anew for every scenario.
 */
public final class World {

    private static Playwright playwright;
    private static Browser browser;
    private static BackDoor backDoor;
    private static BrowserContext context;
    private static Page page;

    @BeforeAll
    public static void launchBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions()
                .setHeadless(E2eConfig.HEADLESS)
                .setSlowMo(E2eConfig.SLOW_MO));
        APIRequestContext api = playwright.request().newContext();
        backDoor = new BackDoor(api, E2eConfig.BASE_URL);
    }

    @AfterAll
    public static void closeBrowser() {
        if (playwright != null) {
            playwright.close();
        }
    }

    @Before
    public void openPage() {
        context = browser.newContext(new Browser.NewContextOptions().setBaseURL(E2eConfig.BASE_URL));
        page = context.newPage();
    }

    @After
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
