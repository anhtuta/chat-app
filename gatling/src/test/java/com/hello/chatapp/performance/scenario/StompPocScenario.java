package com.hello.chatapp.performance.scenario;

import com.hello.chatapp.performance.config.PerformanceTestConfig;
import com.hello.chatapp.performance.protocol.StompOverSockJs;
import io.gatling.javaapi.core.ChainBuilder;
import io.gatling.javaapi.core.ScenarioBuilder;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static io.gatling.javaapi.core.CoreDsl.doIf;
import static io.gatling.javaapi.core.CoreDsl.during;
import static io.gatling.javaapi.core.CoreDsl.exec;
import static io.gatling.javaapi.core.CoreDsl.jsonPath;
import static io.gatling.javaapi.core.CoreDsl.pause;
import static io.gatling.javaapi.core.CoreDsl.regex;
import static io.gatling.javaapi.core.CoreDsl.scenario;
import static io.gatling.javaapi.http.HttpDsl.http;
import static io.gatling.javaapi.http.HttpDsl.status;
import static io.gatling.javaapi.http.HttpDsl.ws;

/**
 * SockJS/STOMP feasibility proof (plan record t-44, Phase 3).
 *
 * <p>One virtual user follows the frontend's path: HTTP login, the SockJS info
 * request, the SockJS WebSocket transport with the same session cookie, STOMP
 * CONNECT, subscriptions to one group and the user's sidebar updates, one
 * correlated send/receive, a connected hold with heartbeats, and a clean
 * DISCONNECT with a receipt.
 */
public final class StompPocScenario {

    /**
     * Name of the check that matches the broadcast; Gatling times it from the SEND,
     * so it is the send-to-receive latency.
     */
    public static final String SEND_RECEIVE = "stomp-send-receive";

    /** Name of the SockJS WebSocket connect request; its response time covers the handshake. */
    public static final String SOCKJS_CONNECT = "sockjs-open";

    /** Identifies the messages of one Gatling run so they can be found and deleted. */
    public static final String RUN_ID = UUID.randomUUID().toString().substring(0, 8);

    /** The interval the frontend offers for outgoing and incoming STOMP heartbeats. */
    private static final long CLIENT_HEARTBEAT_MILLIS = 4000L;

    private static final Duration AWAIT_TIMEOUT = Duration.ofSeconds(5);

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
                .exec(session -> session
                        // sockjs-client uses a 3-digit server id and a random session id in the transport URL.
                        .set("sockJsServerId", String.format("%03d", ThreadLocalRandom.current().nextInt(1000)))
                        .set("sockJsSessionId", UUID.randomUUID().toString().replace("-", ""))
                        .set("corrId", UUID.randomUUID().toString()))
                .exec(http("sockjs-info")
                        .get("/ws/info")
                        .check(status().is(200), jsonPath("$.websocket").ofBoolean().is(true)))
                .exec(ws(SOCKJS_CONNECT)
                        .connect("/ws/#{sockJsServerId}/#{sockJsSessionId}/websocket")
                        .await(AWAIT_TIMEOUT).on(ws.checkTextMessage("sockjs-open-frame")
                                .check(regex(StompOverSockJs.SOCKJS_OPEN).exists())))
                .exec(stompConnect())
                .exec(ws("stomp-subscribe-group").sendText(StompOverSockJs.frame("SUBSCRIBE", "",
                        "id:sub-0",
                        "destination:/topic/group.#{groupId}")))
                .exec(ws("stomp-subscribe-updates").sendText(StompOverSockJs.frame("SUBSCRIBE", "",
                        "id:sub-1",
                        "destination:/topic/user.#{username}.group-updates")))
                .exec(sendAndReceive())
                .exec(holdWithHeartbeats())
                .exec(stompDisconnect());
    }

    /**
     * Sends CONNECT and saves how often the server wants client heartbeats ({@code 0} means never).
     */
    private static ChainBuilder stompConnect() {
        return exec(ws("stomp-connect")
                .sendText(StompOverSockJs.frame("CONNECT", "",
                        "accept-version:1.2,1.1,1.0",
                        "heart-beat:" + CLIENT_HEARTBEAT_MILLIS + "," + CLIENT_HEARTBEAT_MILLIS))
                .await(AWAIT_TIMEOUT).on(ws.checkTextMessage("stomp-connected")
                        .matching(regex(StompOverSockJs.inboundCommand("CONNECTED")).exists())
                        .check(regex("heart-beat:[0-9]+,([0-9]+)").saveAs("serverHeartbeatMillis"))));
    }

    /**
     * Sends one group message carrying the run and correlation ids and waits for its broadcast,
     * recorded as {@link #SEND_RECEIVE}.
     */
    private static ChainBuilder sendAndReceive() {
        String body = "{\"groupId\":#{groupId},\"content\":\"gatling run=" + RUN_ID + " corr=#{corrId}\"}";
        return exec(ws("stomp-send")
                .sendText(StompOverSockJs.frame("SEND", body, "destination:/app/group.send"))
                .await(AWAIT_TIMEOUT).on(ws.checkTextMessage(SEND_RECEIVE)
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
                doIf(session -> session.getLong("serverHeartbeatMillis") > 0).then(
                        exec(ws("stomp-heartbeat").sendText(StompOverSockJs.HEARTBEAT))));
    }

    /**
     * Sends DISCONNECT with a receipt, waits for the RECEIPT, then closes the WebSocket.
     */
    private static ChainBuilder stompDisconnect() {
        return exec(ws("stomp-disconnect")
                .sendText(StompOverSockJs.frame("DISCONNECT", "", "receipt:disconnect-#{sockJsSessionId}"))
                .await(AWAIT_TIMEOUT).on(ws.checkTextMessage("stomp-receipt")
                        .matching(regex(StompOverSockJs.inboundCommand("RECEIPT")).exists())
                        .check(regex("receipt-id:disconnect-#{sockJsSessionId}").exists())))
                .exec(ws("sockjs-close").close());
    }

    /**
     * STOMP negotiates the client's send interval as the larger of what both sides offer;
     * when the server wants none, the hold still ticks at the client interval.
     */
    private static long heartbeatIntervalMillis(long serverWantsMillis) {
        return Math.max(CLIENT_HEARTBEAT_MILLIS, serverWantsMillis);
    }
}
