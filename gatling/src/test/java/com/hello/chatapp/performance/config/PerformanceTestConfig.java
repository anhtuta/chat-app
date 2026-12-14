package com.hello.chatapp.performance.config;

/**
 * Centralized environment-based settings for the first Gatling skeleton.
 *
 * <p>The goal is to keep the initial simulation readable while making the
 * target URL and a few workload values easy to override without editing code.
 */
public final class PerformanceTestConfig {

    private static final String DEFAULT_BASE_URL = "http://localhost:9010";
    private static final int DEFAULT_SMOKE_USERS = 1;
    private static final long DEFAULT_PAUSE_MILLIS = 1000L;
    private static final int DEFAULT_SEED_USER_COUNT = 1000;
    private static final String DEFAULT_USER_PASSWORD = "5555";
    private static final double DEFAULT_BOOTSTRAP_USERS_PER_SEC = 2.0;
    private static final double DEFAULT_HISTORY_READERS_PER_SEC = 1.0;
    private static final double DEFAULT_MIXED_USERS_PER_SEC = 1.0;
    private static final int DEFAULT_MIXED_ACTIONS = 10;
    private static final int DEFAULT_RAMP_SECONDS = 30;
    private static final int DEFAULT_STEADY_SECONDS = 120;
    private static final int DEFAULT_HISTORY_PAGE_SIZE = 20;
    private static final int DEFAULT_HISTORY_PAGES = 5;
    /** The backend caps a history page at this size (MessageController#getGroupMessages). */
    private static final int MAX_HISTORY_PAGE_SIZE = 100;
    private static final int DEFAULT_STOMP_USERS = 1;
    private static final int DEFAULT_STOMP_HOLD_SECONDS = 10;
    private static final int DEFAULT_CONNECT_USERS = 100;
    private static final int DEFAULT_CONNECT_HOLD_SECONDS = 60;
    private static final int DEFAULT_FANOUT_USERS = 400;
    private static final double DEFAULT_FANOUT_MESSAGES_PER_SEC = 5.0;
    private static final int DEFAULT_FANOUT_SETTLE_SECONDS = 5;
    private static final int DEFAULT_FANOUT_DRAIN_SECONDS = 5;

    private PerformanceTestConfig() {
    }

    /**
     * Returns how many seeded users ({@code u1..uN}) the generated feeder picks from.
     */
    public static int seedUserCount() {
        return intEnvOrDefault("GATLING_SEED_USER_COUNT", DEFAULT_SEED_USER_COUNT);
    }

    /**
     * Returns the shared password of the seeded users.
     */
    public static String userPassword() {
        return envOrDefault("GATLING_USER_PASSWORD", DEFAULT_USER_PASSWORD);
    }

    /**
     * Returns the steady arrival rate of the bootstrap population (new users per second).
     */
    public static double bootstrapUsersPerSec() {
        return doubleEnvOrDefault("GATLING_BOOTSTRAP_USERS_PER_SEC", DEFAULT_BOOTSTRAP_USERS_PER_SEC);
    }

    /**
     * Returns the steady arrival rate of the history-reader population (new users per second).
     */
    public static double historyReadersPerSec() {
        return doubleEnvOrDefault("GATLING_HISTORY_READERS_PER_SEC", DEFAULT_HISTORY_READERS_PER_SEC);
    }

    /**
     * Returns the steady arrival rate of the mixed REST population (new users per second).
     */
    public static double mixedUsersPerSec() {
        return doubleEnvOrDefault("GATLING_MIXED_USERS_PER_SEC", DEFAULT_MIXED_USERS_PER_SEC);
    }

    /**
     * Returns how many actions a mixed REST user performs after opening the first chat.
     */
    public static int mixedActions() {
        return intEnvOrDefault("GATLING_MIXED_ACTIONS", DEFAULT_MIXED_ACTIONS);
    }

    /**
     * Returns how long the arrival rate ramps from zero to its steady value.
     */
    public static int rampSeconds() {
        return intEnvOrDefault("GATLING_RAMP_SECONDS", DEFAULT_RAMP_SECONDS);
    }

    /**
     * Returns how long the steady arrival rate is held after the ramp.
     */
    public static int steadySeconds() {
        return intEnvOrDefault("GATLING_STEADY_SECONDS", DEFAULT_STEADY_SECONDS);
    }

    /**
     * Returns the number of messages requested per history page, which must be within the backend's
     * {@code 1..100}: a larger value would be capped by the server and stop the "page is full" checks
     * from ever loading older pages.
     */
    public static int historyPageSize() {
        int pageSize = intEnvOrDefault("GATLING_HISTORY_PAGE_SIZE", DEFAULT_HISTORY_PAGE_SIZE);
        if (pageSize < 1 || pageSize > MAX_HISTORY_PAGE_SIZE) {
            throw new IllegalArgumentException(
                    "GATLING_HISTORY_PAGE_SIZE must be between 1 and " + MAX_HISTORY_PAGE_SIZE + ", got " + pageSize);
        }
        return pageSize;
    }

    /**
     * Returns the maximum number of history pages a history reader loads, including the first.
     */
    public static int historyPages() {
        return intEnvOrDefault("GATLING_HISTORY_PAGES", DEFAULT_HISTORY_PAGES);
    }

    /**
     * Returns the backend base URL for HTTP simulations.
     */
    public static String baseUrl() {
        return envOrDefault("GATLING_BASE_URL", DEFAULT_BASE_URL);
    }

    /**
     * Returns the WebSocket base URL, derived from {@link #baseUrl()} ({@code http} to {@code ws}).
     */
    public static String wsBaseUrl() {
        return baseUrl().replaceFirst("^http", "ws");
    }

    /**
     * Returns the number of virtual users for the SockJS/STOMP proof of concept.
     */
    public static int stompUsers() {
        return intEnvOrDefault("GATLING_STOMP_USERS", DEFAULT_STOMP_USERS);
    }

    /**
     * Returns how long a STOMP client stays connected, sending heartbeats, before disconnecting.
     */
    public static int stompHoldSeconds() {
        return intEnvOrDefault("GATLING_STOMP_HOLD_SECONDS", DEFAULT_STOMP_HOLD_SECONDS);
    }

    /**
     * Returns how many distinct users the connection-capacity simulation connects.
     */
    public static int connectUsers() {
        return intEnvOrDefault("GATLING_CONNECT_USERS", DEFAULT_CONNECT_USERS);
    }

    /**
     * Returns how long all connection-capacity users stay connected together after the ramp.
     */
    public static int connectHoldSeconds() {
        return intEnvOrDefault("GATLING_CONNECT_HOLD_SECONDS", DEFAULT_CONNECT_HOLD_SECONDS);
    }

    /**
     * Returns how many fanout-fixture users ({@code u601} upwards) the fanout simulation connects.
     */
    public static int fanoutUsers() {
        return intEnvOrDefault("GATLING_FANOUT_USERS", DEFAULT_FANOUT_USERS);
    }

    /**
     * Returns the total message rate of the fanout simulation, spread over all connected users.
     */
    public static double fanoutMessagesPerSec() {
        return doubleEnvOrDefault("GATLING_FANOUT_MESSAGES_PER_SEC", DEFAULT_FANOUT_MESSAGES_PER_SEC);
    }

    /**
     * Returns the wait between the end of the connection ramp and the first timed message.
     */
    public static int fanoutSettleSeconds() {
        return intEnvOrDefault("GATLING_FANOUT_SETTLE_SECONDS", DEFAULT_FANOUT_SETTLE_SECONDS);
    }

    /**
     * Returns how long receivers keep collecting messages after the last send.
     */
    public static int fanoutDrainSeconds() {
        return intEnvOrDefault("GATLING_FANOUT_DRAIN_SECONDS", DEFAULT_FANOUT_DRAIN_SECONDS);
    }

    /**
     * Returns the number of virtual users for the smoke run.
     */
    public static int smokeUsers() {
        return intEnvOrDefault("GATLING_SMOKE_USERS", DEFAULT_SMOKE_USERS);
    }

    /**
     * Returns the pause duration between smoke-test requests in milliseconds.
     */
    public static long pauseMillis() {
        return longEnvOrDefault("GATLING_PAUSE_MILLIS", DEFAULT_PAUSE_MILLIS);
    }

    private static String envOrDefault(String key, String defaultValue) {
        String value = System.getenv(key);
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        return value;
    }

    private static int intEnvOrDefault(String key, int defaultValue) {
        String value = System.getenv(key);
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        return Integer.parseInt(value);
    }

    private static long longEnvOrDefault(String key, long defaultValue) {
        String value = System.getenv(key);
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        return Long.parseLong(value);
    }

    private static double doubleEnvOrDefault(String key, double defaultValue) {
        String value = System.getenv(key);
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        return Double.parseDouble(value);
    }
}
