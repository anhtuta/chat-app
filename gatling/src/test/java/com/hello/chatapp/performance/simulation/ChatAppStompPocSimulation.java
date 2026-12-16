package com.hello.chatapp.performance.simulation;

import com.hello.chatapp.performance.config.PerformanceTestConfig;
import com.hello.chatapp.performance.scenario.ChatAppRequests;
import com.hello.chatapp.performance.scenario.StompPocScenario;
import io.gatling.javaapi.core.Simulation;

import static io.gatling.javaapi.core.CoreDsl.atOnceUsers;
import static io.gatling.javaapi.core.CoreDsl.details;
import static io.gatling.javaapi.core.CoreDsl.global;

/**
 * SockJS/STOMP feasibility proof: a few users connect, send one correlated
 * message each, stay connected, and disconnect cleanly.
 *
 * <p>Any failure fails the run: the point is protocol correctness, not capacity.
 */
public class ChatAppStompPocSimulation extends Simulation {

    public ChatAppStompPocSimulation() {
        setUp(
                StompPocScenario.stompPoc()
                        .injectOpen(atOnceUsers(PerformanceTestConfig.stompUsers()))
        ).protocols(ChatAppRequests.httpProtocol())
                .assertions(
                        global().failedRequests().count().is(0L),
                        // Starter SLOs: WebSocket connect p95 < 3 s, send-to-receive p95 < 1 s.
                        // "sockjs-open" is the WebSocket connect request, so it includes the handshake.
                        details(StompPocScenario.SOCKJS_CONNECT).responseTime().percentile(95.0).lt(3000),
                        details(StompPocScenario.SEND_RECEIVE).responseTime().percentile(95.0).lt(1000)
                );
    }
}
