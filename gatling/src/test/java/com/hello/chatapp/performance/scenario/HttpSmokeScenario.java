package com.hello.chatapp.performance.scenario;

import com.hello.chatapp.performance.config.PerformanceTestConfig;
import io.gatling.javaapi.core.ScenarioBuilder;

import java.time.Duration;

import static io.gatling.javaapi.core.CoreDsl.csv;
import static io.gatling.javaapi.core.CoreDsl.scenario;

/**
 * Small HTTP-only scenario used to prove the Gatling project shape and session
 * handling before adding more complex workloads.
 */
public final class HttpSmokeScenario {

    private HttpSmokeScenario() {
    }

    /**
     * Smoke flow: login, validate the session, load groups, then load the
     * latest history page of a random group that has messages.
     */
    public static ScenarioBuilder smoke() {
        Duration pause = Duration.ofMillis(PerformanceTestConfig.pauseMillis());
        return scenario("chat-app-http-smoke")
                .feed(csv("feeders/test-users.csv").circular())
                .exec(ChatAppRequests.login())
                .pause(pause)
                .exec(ChatAppRequests.checkSession())
                .pause(pause)
                .exec(ChatAppRequests.listGroups())
                .pause(pause)
                .exec(ChatAppRequests.latestHistoryPage());
    }
}
