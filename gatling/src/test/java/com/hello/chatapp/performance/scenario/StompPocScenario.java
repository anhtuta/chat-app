package com.hello.chatapp.performance.scenario;

import com.hello.chatapp.performance.config.PerformanceTestConfig;
import com.hello.chatapp.performance.protocol.StompOverSockJs;
import io.gatling.javaapi.core.ChainBuilder;
import io.gatling.javaapi.core.ScenarioBuilder;

import java.time.Duration;
import java.util.UUID;

import static io.gatling.javaapi.core.CoreDsl.during;
import static io.gatling.javaapi.core.CoreDsl.exec;
import static io.gatling.javaapi.core.CoreDsl.pause;
import static io.gatling.javaapi.core.CoreDsl.regex;
import static io.gatling.javaapi.core.CoreDsl.scenario;
import static io.gatling.javaapi.http.HttpDsl.ws;

/**
 * SockJS/STOMP feasibility proof (plan record t-44, Phase 3).
 *
 * <p>One virtual user follows the frontend's path: HTTP login, the SockJS info
 * request, the SockJS WebSocket transport with the same session cookie, STOMP
 * CONNECT, subscriptions to one group and the user's sidebar updates, probes
 * until the group subscription delivers, one correlated send/receive, a
 * connected hold with heartbeats, and a clean DISCONNECT with a receipt.
 */
public final class StompPocScenario {

    /**
     * Name of the check that matches the broadcast; Gatling times it from the SEND,
     * so it is the send-to-receive latency.
     */
    public static final String SEND_RECEIVE = "stomp-send-receive";

    /** Name of the SockJS WebSocket connect request; its response time covers the handshake. */
    public static final String SOCKJS_CONNECT = StompChains.SOCKJS_CONNECT;

    /** Most readiness probes a user sends before the measured SEND goes ahead anyway. */
    private static final int MAX_READINESS_PROBES = 5;

    /** How long one readiness probe waits for its broadcast before the next one is sent. */
    private static final Duration PROBE_TIMEOUT = Duration.ofSeconds(1);

    private StompPocScenario() {
    }

    /**
     * Builds the proof-of-concept flow for one connected user.
     */
    public static ScenarioBuilder stompPoc() {
        return scenario("stomp-poc")
                .feed(HttpBaselineScenarios.seededUsers())
                .exec(ChatAppRequests.login())
                .exec(ChatAppRequests.listGroups())
                .exec(session -> session.set("corrId", UUID.randomUUID().toString()))
                .exec(StompChains.openSockJs())
                .exec(StompChains.connect())
                .exec(StompChains.subscribeGroupAndUpdates())
                .exec(StompChains.awaitSubscriptionReady(MAX_READINESS_PROBES, PROBE_TIMEOUT))
                .exec(sendAndReceive())
                .exec(holdWithHeartbeats())
                .exec(StompChains.disconnect());
    }

    /**
     * Sends one group message carrying the run and correlation ids and waits for its broadcast,
     * recorded as {@link #SEND_RECEIVE}.
     */
    private static ChainBuilder sendAndReceive() {
        String body = "{\"groupId\":#{groupId},\"content\":\"gatling run=" + StompChains.RUN_ID + " corr=#{corrId}\"}";
        return exec(ws("stomp-send")
                .sendText(StompOverSockJs.frame("SEND", body, "destination:/app/group.send"))
                .await(StompChains.AWAIT_TIMEOUT).on(ws.checkTextMessage(SEND_RECEIVE)
                        // Other users may post to the same group; only our correlation id counts.
                        .matching(regex("#{corrId}").exists())
                        .check(
                                regex(StompOverSockJs.inboundCommand("MESSAGE")).exists(),
                                regex("destination:/topic/group\\.#{groupId}\\\\n").exists())));
    }

    /**
     * Stays connected for the configured hold, sending a STOMP heartbeat when the server asked for them.
     */
    private static ChainBuilder holdWithHeartbeats() {
        return during(Duration.ofSeconds(PerformanceTestConfig.stompHoldSeconds())).on(
                pause(session -> Duration.ofMillis(heartbeatIntervalMillis(session.getLong("serverHeartbeatMillis")))),
                StompChains.heartbeatIfAsked());
    }

    /**
     * STOMP negotiates the client's send interval as the larger of what both sides offer;
     * when the server wants none, the hold still ticks at the client interval.
     */
    private static long heartbeatIntervalMillis(long serverWantsMillis) {
        return Math.max(StompChains.CLIENT_HEARTBEAT_MILLIS, serverWantsMillis);
    }
}
