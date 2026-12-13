package com.hello.chatapp.performance.scenario;

import com.hello.chatapp.performance.config.PerformanceTestConfig;
import io.gatling.javaapi.core.ScenarioBuilder;

import java.time.Duration;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Stream;

import static io.gatling.javaapi.core.CoreDsl.doIf;
import static io.gatling.javaapi.core.CoreDsl.group;
import static io.gatling.javaapi.core.CoreDsl.pause;
import static io.gatling.javaapi.core.CoreDsl.scenario;

/**
 * HTTP populations for the baseline and load profiles (plan record t-44, Phase 2).
 */
public final class HttpBaselineScenarios {

    /** Group name used for the bootstrap journey assertion. */
    public static final String BOOTSTRAP_GROUP = "bootstrap";

    private HttpBaselineScenarios() {
    }

    /**
     * A user opening the app: login, session check, group list and the latest
     * history page, back to back as the frontend does it, timed as one journey.
     */
    public static ScenarioBuilder bootstrap() {
        return scenario("bootstrap")
                .feed(seededUsers())
                .exec(group(BOOTSTRAP_GROUP).on(
                        ChatAppRequests.login(),
                        ChatAppRequests.checkSession(),
                        ChatAppRequests.listGroups(),
                        ChatAppRequests.latestHistoryPage()));
    }

    /**
     * A user scrolling back through one group's history: loads the latest page,
     * then older pages with think time until a page is not full or the page limit is reached.
     */
    public static ScenarioBuilder historyReaders() {
        int pageSize = PerformanceTestConfig.historyPageSize();
        Duration minThink = Duration.ofMillis(PerformanceTestConfig.pauseMillis());
        return scenario("history-readers")
                .feed(seededUsers())
                .exec(ChatAppRequests.login())
                .exec(ChatAppRequests.listGroups())
                .exec(ChatAppRequests.latestHistoryPage())
                .repeat(PerformanceTestConfig.historyPages() - 1).on(
                        // A page shorter than pageSize means the start of history was reached.
                        doIf(session -> session.getInt(ChatAppRequests.HISTORY_PAGE_COUNT) >= pageSize).then(
                                pause(minThink, minThink.multipliedBy(2)),
                                ChatAppRequests.olderHistoryPage()));
    }

    /**
     * Endless feeder over the seeded users {@code u1..uN}, picked at random so
     * concurrent virtual users rarely share an account.
     */
    private static Iterator<Map<String, Object>> seededUsers() {
        int userCount = PerformanceTestConfig.seedUserCount();
        String password = PerformanceTestConfig.userPassword();
        return Stream.generate(() -> Map.<String, Object>of(
                        "username", "u" + ThreadLocalRandom.current().nextInt(1, userCount + 1),
                        "password", password))
                .iterator();
    }
}
