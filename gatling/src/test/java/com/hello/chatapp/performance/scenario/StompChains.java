package com.hello.chatapp.performance.scenario;

import com.hello.chatapp.performance.config.PerformanceTestConfig;
import com.hello.chatapp.performance.protocol.StompOverSockJs;
import io.gatling.javaapi.core.ChainBuilder;

import java.time.Duration;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.IntStream;

import static io.gatling.javaapi.core.CoreDsl.doIf;
import static io.gatling.javaapi.core.CoreDsl.exec;
import static io.gatling.javaapi.core.CoreDsl.jsonPath;
import static io.gatling.javaapi.core.CoreDsl.regex;
import static io.gatling.javaapi.core.CoreDsl.repeat;
import static io.gatling.javaapi.http.HttpDsl.http;
import static io.gatling.javaapi.http.HttpDsl.status;
import static io.gatling.javaapi.http.HttpDsl.ws;

/**
 * SockJS/STOMP steps shared by the STOMP scenarios. They expect a logged-in session.
 */
public final class StompChains {

    /** Name of the SockJS WebSocket connect request; its response time covers the handshake. */
    static final String SOCKJS_CONNECT = "sockjs-open";

    /** Identifies the messages of one Gatling run so they can be found and deleted. */
    public static final String RUN_ID = UUID.randomUUID().toString().substring(0, 8);

    /** The interval the frontend offers for outgoing and incoming STOMP heartbeats. */
    static final long CLIENT_HEARTBEAT_MILLIS = 4000L;

    static final Duration AWAIT_TIMEOUT = Duration.ofSeconds(5);

    /** Most readiness probes a user sends before the scenario goes ahead anyway. */
    private static final int MAX_READINESS_PROBES = 5;

    /** How long one readiness probe waits for its broadcast before the next one is sent. */
    private static final Duration PROBE_TIMEOUT = Duration.ofSeconds(1);

    /** Session key set once a readiness probe's broadcast has arrived. */
    static final String SUBSCRIPTION_READY = "subscriptionReady";

    private StompChains() {
    }

    /**
     * Feeder over the {@code count} seeded users from {@code u<first>} upwards, one each, so concurrent connections
     * belong to distinct users.
     *
     * @throws IllegalArgumentException if fewer than {@code count} users are seeded from {@code u<first>} upwards
     */
    static Iterator<Map<String, Object>> distinctUsersFrom(int first, int count) {
        int available = PerformanceTestConfig.seedUserCount() - first + 1;
        if (count > available) {
            throw new IllegalArgumentException(count + " distinct users from u" + first + " requested, but only "
                    + available + " are seeded (GATLING_SEED_USER_COUNT)");
        }
        String password = PerformanceTestConfig.userPassword();
        return IntStream.range(first, first + count)
                .mapToObj(user -> Map.<String, Object>of("username", "u" + user, "password", password))
                .iterator();
    }

    /**
     * Follows sockjs-client's WebSocket transport: the info request, then the transport URL, waiting for the
     * SockJS {@code o} frame (recorded as {@code sockjs-open-frame}). Saves {@code sockJsSessionId}.
     */
    static ChainBuilder openSockJs() {
        return exec(session -> session
                // sockjs-client uses a 3-digit server id and a random session id in the transport URL.
                .set("sockJsServerId", String.format("%03d", ThreadLocalRandom.current().nextInt(1000)))
                .set("sockJsSessionId", UUID.randomUUID().toString().replace("-", "")))
                .exec(http("sockjs-info")
                        .get("/ws/info")
                        .check(status().is(200), jsonPath("$.websocket").ofBoolean().is(true)))
                .exec(ws(SOCKJS_CONNECT)
                        .connect("/ws/#{sockJsServerId}/#{sockJsSessionId}/websocket")
                        .await(AWAIT_TIMEOUT).on(ws.checkTextMessage("sockjs-open-frame")
                                .check(regex(StompOverSockJs.SOCKJS_OPEN).exists())));
    }

    /**
     * Sends CONNECT and saves how often the server wants client heartbeats ({@code 0} means never).
     */
    static ChainBuilder connect() {
        return exec(ws("stomp-connect")
                .sendText(StompOverSockJs.frame("CONNECT", "",
                        "accept-version:1.2,1.1,1.0",
                        "heart-beat:" + CLIENT_HEARTBEAT_MILLIS + "," + CLIENT_HEARTBEAT_MILLIS))
                .await(AWAIT_TIMEOUT).on(ws.checkTextMessage("stomp-connected")
                        .matching(regex(StompOverSockJs.inboundCommand("CONNECTED")).exists())
                        .check(regex("heart-beat:[0-9]+,([0-9]+)").saveAs("serverHeartbeatMillis"))));
    }

    /**
     * Subscribes to {@code /topic/group.{groupId}} and the user's sidebar updates, as the frontend does in a chat.
     */
    static ChainBuilder subscribeGroupAndUpdates() {
        return exec(ws("stomp-subscribe-group").sendText(StompOverSockJs.frame("SUBSCRIBE", "",
                "id:sub-0",
                "destination:/topic/group.#{groupId}")))
                .exec(ws("stomp-subscribe-updates").sendText(StompOverSockJs.frame("SUBSCRIBE", "",
                        "id:sub-1",
                        "destination:/topic/user.#{username}.group-updates")));
    }

    /**
     * Sends probe messages to the group until one's broadcast arrives, at most {@link #MAX_READINESS_PROBES}.
     *
     * <p>The broker does not acknowledge SUBSCRIBE and the backend does not order a session's inbound frames, so a
     * SEND right after SUBSCRIBE can be broadcast before the subscription is registered. Receiving a probe proves
     * it is. The probe checks are silent: a missed probe is not a failed request and does not end the run. If no
     * probe arrives, {@link #SUBSCRIPTION_READY} stays unset and the caller's next checked SEND reports the problem.
     */
    static ChainBuilder awaitSubscriptionReady() {
        String body = "{\"groupId\":#{groupId},\"content\":\"gatling run=" + RUN_ID
                + " probe corr=#{probeCorrId}\"}";
        return repeat(MAX_READINESS_PROBES).on(
                doIf(session -> !session.contains(SUBSCRIPTION_READY)).then(
                        exec(session -> session.set("probeCorrId", UUID.randomUUID().toString())),
                        exec(ws("stomp-readiness-probe")
                                .sendText(StompOverSockJs.frame("SEND", body, "destination:/app/group.send"))
                                .await(PROBE_TIMEOUT).on(ws.checkTextMessage("stomp-readiness-probe")
                                        // The group broadcast, not the sidebar update that previews the same text.
                                        .matching(regex("/topic/group\\.#{groupId}\\\\n.*corr=#{probeCorrId}").exists())
                                        .check(regex(StompOverSockJs.inboundCommand("MESSAGE")).saveAs(SUBSCRIPTION_READY))
                                        .silent()))));
    }

    /**
     * Sends a STOMP heartbeat if the server asked for them at CONNECT.
     */
    static ChainBuilder heartbeatIfAsked() {
        return doIf(session -> session.getLong("serverHeartbeatMillis") > 0).then(
                exec(ws("stomp-heartbeat").sendText(StompOverSockJs.HEARTBEAT)));
    }

    /**
     * Sends DISCONNECT with a receipt, waits for the RECEIPT, then closes the WebSocket.
     */
    static ChainBuilder disconnect() {
        return exec(ws("stomp-disconnect")
                .sendText(StompOverSockJs.frame("DISCONNECT", "", "receipt:disconnect-#{sockJsSessionId}"))
                .await(AWAIT_TIMEOUT).on(ws.checkTextMessage("stomp-receipt")
                        .matching(regex(StompOverSockJs.inboundCommand("RECEIPT")).exists())
                        .check(regex("receipt-id:disconnect-#{sockJsSessionId}").exists())))
                .exec(ws("sockjs-close").close());
    }
}
