package com.tahelaev.e2e.support;

/**
 * Where the stack under test runs and how the browser behaves. Each value is read from a system property
 * (-De2e.baseUrl=...) or, failing that, an environment variable (E2E_BASE_URL=...).
 */
public final class E2eConfig {

    /** The frontend; it proxies /api to the backend, so the tests' back door goes through it too. */
    public static final String BASE_URL = read("e2e.baseUrl", "E2E_BASE_URL", "http://localhost");
    /** Password of the seeded demo accounts (docker/init.sql). */
    public static final String PASSWORD = read("e2e.password", "E2E_PASSWORD", "password");
    /** Set to false to watch the browser. Put it back before committing. */
    public static final boolean HEADLESS = Boolean.parseBoolean(read("e2e.headless", "E2E_HEADLESS", "true"));
    /** Milliseconds Playwright waits before each action, to follow a headed run. */
    public static final double SLOW_MO = Double.parseDouble(read("e2e.slowMo", "E2E_SLOW_MO", "0"));

    private E2eConfig() {
    }

    private static String read(String property, String env, String fallback) {
        String value = System.getProperty(property);
        if (value == null || value.isBlank()) {
            value = System.getenv(env);
        }
        return value == null || value.isBlank() ? fallback : value;
    }
}
