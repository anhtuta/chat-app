package com.hello.chatapp.performance.simulation;

import com.hello.chatapp.performance.config.PerformanceTestConfig;
import com.hello.chatapp.performance.scenario.ChatAppRequests;
import com.hello.chatapp.performance.scenario.StompChains;
import com.hello.chatapp.performance.scenario.StompFanoutScenario;
import com.hello.chatapp.performance.support.DeliveryTracker;
import com.hello.chatapp.performance.support.GeneratorMonitor;
import com.hello.chatapp.performance.support.RunClock;
import io.gatling.javaapi.core.Simulation;

import static io.gatling.javaapi.core.CoreDsl.global;

/**
 * Group fanout on the {@code PerformanceGroupSeeder} fixture: correlated messages at
 * {@code GATLING_FANOUT_MESSAGES_PER_SEC} across small, medium and large groups, with missing and duplicate
 * deliveries counted per receiver. Correctness-focused: any failure, including one missed message, fails the run.
 */
public class ChatAppStompFanoutSimulation extends Simulation {

    /**
     * Frames a receiver may hold between two collection ticks; an overflow would drop frames and show up as
     * missing messages.
     */
    private static final int UNMATCHED_BUFFER_SIZE = 10_000;

    private final DeliveryTracker tracker = new DeliveryTracker(StompChains.RUN_ID);
    private final GeneratorMonitor monitor = new GeneratorMonitor();

    public ChatAppStompFanoutSimulation() {
        setUp(
                StompFanoutScenario.fanout(tracker)
                        .injectOpen(ChatAppStompConnectionSimulation.arrivals(PerformanceTestConfig.fanoutUsers()))
        ).protocols(ChatAppRequests.httpProtocol().wsUnmatchedInboundMessageBufferSize(UNMATCHED_BUFFER_SIZE))
                // The send-to-receive SLO (p95 < 1 s) is checked per receiver by the delivery check, so a failed
                // request covers latency as well as missing and duplicate messages.
                .assertions(global().failedRequests().count().is(0L));
    }

    /**
     * Starts the run clock, which the scenario's phases are timed from, and the load-generator monitor.
     */
    @Override
    public void before() {
        RunClock.start();
        monitor.start();
    }

    /**
     * Prints the delivery tally per group class and the load generator's CPU and heap use.
     */
    @Override
    public void after() {
        System.out.println(tracker.summary());
        System.out.println(monitor.stopAndSummarize());
    }
}
