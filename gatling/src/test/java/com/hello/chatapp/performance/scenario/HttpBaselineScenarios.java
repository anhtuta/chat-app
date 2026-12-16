package com.hello.chatapp.performance.scenario;

import com.hello.chatapp.performance.config.PerformanceTestConfig;
import io.gatling.javaapi.core.ChainBuilder;
import io.gatling.javaapi.core.ScenarioBuilder;

import java.time.Duration;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Stream;

import static io.gatling.javaapi.core.CoreDsl.doIf;
import static io.gatling.javaapi.core.CoreDsl.exec;
import static io.gatling.javaapi.core.CoreDsl.group;
import static io.gatling.javaapi.core.CoreDsl.pause;
import static io.gatling.javaapi.core.CoreDsl.percent;
import static io.gatling.javaapi.core.CoreDsl.randomSwitch;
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
     * A user who stays in the app and moves around: mostly reads, with mark-read as the safe write.
     *
     * <p>After login the user opens a chat, then performs {@code GATLING_MIXED_ACTIONS} actions with
     * think time between them, picked at random:
     * <ul>
     *   <li>40% switch chat: refresh the group list (picks another group), load the latest page, mark it read;</li>
     *   <li>40% scroll back one page in the current chat, while older pages remain;</li>
     *   <li>20% open the current group's details.</li>
     * </ul>
     */
    public static ScenarioBuilder mixedRest() {
        int pageSize = PerformanceTestConfig.historyPageSize();
        Duration minThink = Duration.ofMillis(PerformanceTestConfig.pauseMillis());
        ChainBuilder switchChat = exec(
                // Forget the previous group's newest message, so a failed or empty history page
                // skips mark-read instead of sending that id to the new group.
                exec(session -> session.remove(ChatAppRequests.LATEST_MESSAGE_ID)),
                ChatAppRequests.listGroups(),
                ChatAppRequests.latestHistoryPage(),
                doIf(session -> session.contains(ChatAppRequests.LATEST_MESSAGE_ID))
                        .then(ChatAppRequests.markGroupRead()));
        return scenario("mixed-rest")
                .feed(seededUsers())
                .exec(ChatAppRequests.login())
                .exec(switchChat)
                .repeat(PerformanceTestConfig.mixedActions()).on(
                        pause(minThink, minThink.multipliedBy(2)),
                        randomSwitch().on(
                                percent(40.0).then(switchChat),
                                percent(40.0).then(
                                        // A page shorter than pageSize means the start of history was reached.
                                        doIf(session -> session.getInt(ChatAppRequests.HISTORY_PAGE_COUNT) >= pageSize)
                                                .then(ChatAppRequests.olderHistoryPage())),
                                percent(20.0).then(ChatAppRequests.groupDetails())));
    }

    /**
     * Endless feeder over the seeded users {@code u1..uN}, picked at random so
     * concurrent virtual users rarely share an account.
     */
    static Iterator<Map<String, Object>> seededUsers() {
        int userCount = PerformanceTestConfig.seedUserCount();
        String password = PerformanceTestConfig.userPassword();
        return Stream.generate(() -> Map.<String, Object>of(
                        "username", "u" + ThreadLocalRandom.current().nextInt(1, userCount + 1),
                        "password", password))
                .iterator();
    }
}
