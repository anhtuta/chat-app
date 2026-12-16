package com.hello.chatapp.performance.simulation;

import com.hello.chatapp.performance.config.PerformanceTestConfig;
import com.hello.chatapp.performance.scenario.ChatAppRequests;
import com.hello.chatapp.performance.scenario.HttpBaselineScenarios;
import io.gatling.javaapi.core.OpenInjectionStep;
import io.gatling.javaapi.core.Simulation;

import static io.gatling.javaapi.core.CoreDsl.constantUsersPerSec;
import static io.gatling.javaapi.core.CoreDsl.details;
import static io.gatling.javaapi.core.CoreDsl.forAll;
import static io.gatling.javaapi.core.CoreDsl.global;
import static io.gatling.javaapi.core.CoreDsl.rampUsersPerSec;

/**
 * HTTP baseline: bootstrap users, history readers and mixed REST users arrive at a steady rate (open model).
 *
 * <p>The defaults are the "baseline" starter workload from the plan record. Raise
 * the arrival rates through environment variables to run the "load" profile; see
 * {@code gatling/README.md}.
 */
public class ChatAppHttpBaselineSimulation extends Simulation {

    public ChatAppHttpBaselineSimulation() {
        setUp(
                HttpBaselineScenarios.bootstrap()
                        .injectOpen(rampThenHold(PerformanceTestConfig.bootstrapUsersPerSec())),
                HttpBaselineScenarios.historyReaders()
                        .injectOpen(rampThenHold(PerformanceTestConfig.historyReadersPerSec())),
                HttpBaselineScenarios.mixedRest()
                        .injectOpen(rampThenHold(PerformanceTestConfig.mixedUsersPerSec()))
        ).protocols(ChatAppRequests.httpProtocol())
                .assertions(
                        global().failedRequests().percent().lt(1.0),
                        // Starter SLO: login/bootstrap journey p95 < 2 s.
                        details(HttpBaselineScenarios.BOOTSTRAP_GROUP).responseTime().percentile(95.0).lt(2000),
                        // TODO: The starter read-API SLO is p95 < 500 ms and p99 < 1 s, but group history has a
                        //  deliberate 500 ms demo delay (MessageController#fakeDelay), so every request is held to
                        //  p95 < 1 s and p99 < 1.5 s for now. Agree per-request targets once Phase 0 is settled.
                        forAll().responseTime().percentile(95.0).lt(1000),
                        forAll().responseTime().percentile(99.0).lt(1500)
                );
    }

    /**
     * Ramps the arrival rate from zero to {@code usersPerSec}, then holds it.
     */
    private static OpenInjectionStep[] rampThenHold(double usersPerSec) {
        return new OpenInjectionStep[] {
                rampUsersPerSec(0).to(usersPerSec).during(PerformanceTestConfig.rampSeconds()),
                constantUsersPerSec(usersPerSec).during(PerformanceTestConfig.steadySeconds())
        };
    }
}
