package com.hello.chatapp.performance.scenario;

import com.hello.chatapp.performance.config.PerformanceTestConfig;
import com.hello.chatapp.performance.support.RunClock;
import io.gatling.javaapi.core.ScenarioBuilder;

import java.time.Duration;

import static io.gatling.javaapi.core.CoreDsl.pause;
import static io.gatling.javaapi.core.CoreDsl.scenario;

/**
 * Connection capacity (plan record t-44, Phase 4): distinct users connect over SockJS/STOMP, subscribe as in an open
 * chat, and stay connected without sending until a common end time, then disconnect.
 */
public final class StompConnectionScenario {

    private StompConnectionScenario() {
    }

    /**
     * Builds the flow. All users stay connected together for {@code GATLING_CONNECT_HOLD_SECONDS} after the ramp.
     */
    public static ScenarioBuilder connections() {
        double holdUntilSecond = PerformanceTestConfig.rampSeconds() + PerformanceTestConfig.connectHoldSeconds();
        return scenario("stomp-connections")
                .feed(StompChains.distinctUsersFrom(1, PerformanceTestConfig.connectUsers()))
                .exec(ChatAppRequests.login())
                .exec(ChatAppRequests.listGroups())
                .exec(StompChains.openSockJs())
                .exec(StompChains.connect())
                .exec(StompChains.subscribeGroupAndUpdates())
                .exitHereIfFailed()
                .asLongAs(session -> System.currentTimeMillis() < RunClock.atSecond(holdUntilSecond)).on(
                        pause(session -> Duration.ofMillis(Math.clamp(
                                RunClock.atSecond(holdUntilSecond) - System.currentTimeMillis(),
                                0, StompChains.CLIENT_HEARTBEAT_MILLIS))),
                        StompChains.heartbeatIfAsked())
                .exec(StompChains.disconnect());
    }
}
