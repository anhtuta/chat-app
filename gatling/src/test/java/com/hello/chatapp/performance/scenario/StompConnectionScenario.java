package com.hello.chatapp.performance.scenario;

import com.hello.chatapp.performance.config.PerformanceTestConfig;
import com.hello.chatapp.performance.support.ReadyGate;
import io.gatling.javaapi.core.ScenarioBuilder;

import java.time.Duration;

import static io.gatling.javaapi.core.CoreDsl.pause;
import static io.gatling.javaapi.core.CoreDsl.scenario;

/**
 * Connection capacity (plan record t-44, Phase 4): distinct users connect over SockJS/STOMP, subscribe as in an open
 * chat, and stay connected without sending until a common end time, then disconnect.
 */
public final class StompConnectionScenario {

    /** Longest wait between two looks at the gate while users are still connecting. */
    private static final long GATE_POLL_MILLIS = 1000L;

    private StompConnectionScenario() {
    }

    /**
     * Builds the flow. All users stay connected together for {@code GATLING_CONNECT_HOLD_SECONDS} after {@code gate}
     * opens, which is when the last of them has connected or failed to.
     */
    public static ScenarioBuilder connections(ReadyGate gate) {
        long holdMillis = PerformanceTestConfig.connectHoldSeconds() * 1000L;
        return scenario("stomp-connections")
                .feed(StompChains.distinctUsersFrom(1, PerformanceTestConfig.connectUsers()))
                .exec(ChatAppRequests.login())
                .exec(ChatAppRequests.listGroups())
                .exec(StompChains.openSockJs())
                .exec(StompChains.connect())
                .exec(StompChains.subscribeGroupAndUpdates())
                .exec(session -> {
                    gate.arrive(!session.isFailed());
                    return session;
                })
                .exitHereIfFailed()
                .asLongAs(session -> System.currentTimeMillis() < gate.openMillis() + holdMillis).on(
                        pause(session -> untilNextTick(gate.openMillis(), holdMillis)),
                        StompChains.heartbeatIfAsked())
                .exec(StompChains.disconnect());
    }

    private static Duration untilNextTick(long openMillis, long holdMillis) {
        long now = System.currentTimeMillis();
        long maxPause = now < openMillis ? GATE_POLL_MILLIS : StompChains.CLIENT_HEARTBEAT_MILLIS;
        return Duration.ofMillis(Math.clamp(openMillis + holdMillis - now, 0, maxPause));
    }
}
