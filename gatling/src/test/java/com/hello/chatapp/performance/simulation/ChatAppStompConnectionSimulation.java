package com.hello.chatapp.performance.simulation;

import com.hello.chatapp.performance.config.PerformanceTestConfig;
import com.hello.chatapp.performance.scenario.ChatAppRequests;
import com.hello.chatapp.performance.scenario.StompConnectionScenario;
import com.hello.chatapp.performance.support.GeneratorMonitor;
import com.hello.chatapp.performance.support.ReadyGate;
import com.hello.chatapp.performance.support.RunClock;
import io.gatling.javaapi.core.OpenInjectionStep;
import io.gatling.javaapi.core.Simulation;

import static io.gatling.javaapi.core.CoreDsl.atOnceUsers;
import static io.gatling.javaapi.core.CoreDsl.details;
import static io.gatling.javaapi.core.CoreDsl.global;
import static io.gatling.javaapi.core.CoreDsl.rampUsers;

/**
 * Connection capacity: {@code GATLING_CONNECT_USERS} distinct users connect over {@code GATLING_RAMP_SECONDS}
 * ({@code 0} for a spike, all at once) and, once all have connected, stay connected together for
 * {@code GATLING_CONNECT_HOLD_SECONDS}.
 */
public class ChatAppStompConnectionSimulation extends Simulation {

    /** How long after the ramp the hold starts even if some users are still connecting. */
    private static final int MAX_SETUP_SECONDS = 60;

    private final ReadyGate gate = new ReadyGate(
            PerformanceTestConfig.connectUsers(), PerformanceTestConfig.rampSeconds() + MAX_SETUP_SECONDS);
    private final GeneratorMonitor monitor = new GeneratorMonitor();

    public ChatAppStompConnectionSimulation() {
        setUp(
                StompConnectionScenario.connections(gate).injectOpen(arrivals(PerformanceTestConfig.connectUsers()))
        ).protocols(ChatAppRequests.httpProtocol())
                .assertions(
                        // Starter SLOs: failed requests < 1%, WebSocket connect p95 < 3 s.
                        global().failedRequests().percent().lt(1.0),
                        details("sockjs-open").responseTime().percentile(95.0).lt(3000),
                        details("stomp-connected").responseTime().percentile(95.0).lt(3000)
                );
    }

    /**
     * Starts the run clock and the load-generator monitor.
     */
    @Override
    public void before() {
        RunClock.start();
        monitor.start();
    }

    /**
     * Prints how many users were connected together, and the load generator's CPU and heap use.
     */
    @Override
    public void after() {
        System.out.println(gate.summary());
        System.out.println(monitor.stopAndSummarize());
    }

    /**
     * Spreads {@code users} over the ramp, or starts them all at once when the ramp is {@code 0}.
     */
    static OpenInjectionStep arrivals(int users) {
        int rampSeconds = PerformanceTestConfig.rampSeconds();
        return rampSeconds == 0 ? atOnceUsers(users) : rampUsers(users).during(rampSeconds);
    }
}
