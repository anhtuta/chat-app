package com.hello.chatapp.performance.scenario;

import com.hello.chatapp.performance.config.PerformanceTestConfig;
import com.hello.chatapp.performance.protocol.StompOverSockJs;
import com.hello.chatapp.performance.support.DeliveryTracker;
import com.hello.chatapp.performance.support.RunClock;
import io.gatling.http.action.ws.WsInboundMessage;
import io.gatling.javaapi.core.ChainBuilder;
import io.gatling.javaapi.core.ScenarioBuilder;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static io.gatling.javaapi.core.CoreDsl.asLongAs;
import static io.gatling.javaapi.core.CoreDsl.doIf;
import static io.gatling.javaapi.core.CoreDsl.exec;
import static io.gatling.javaapi.core.CoreDsl.jmesPath;
import static io.gatling.javaapi.core.CoreDsl.pause;
import static io.gatling.javaapi.core.CoreDsl.regex;
import static io.gatling.javaapi.core.CoreDsl.scenario;
import static io.gatling.javaapi.http.HttpDsl.http;
import static io.gatling.javaapi.http.HttpDsl.status;
import static io.gatling.javaapi.http.HttpDsl.ws;

/**
 * Group fanout (plan record t-44, Phase 4) on the {@code PerformanceGroupSeeder} fixture: users of small, medium and
 * large groups connect, prove their subscription with a warm-up message, then send correlated messages at a fixed
 * total rate while every member tallies what it receives in a {@link DeliveryTracker}.
 *
 * <p>Timeline from the run start: users connect during {@code GATLING_RAMP_SECONDS}, wait
 * {@code GATLING_FANOUT_SETTLE_SECONDS}, send during {@code GATLING_STEADY_SECONDS}, keep receiving for
 * {@code GATLING_FANOUT_DRAIN_SECONDS}, then check their deliveries and disconnect.
 */
public final class StompFanoutScenario {

    /** First user of the fixture; see {@code PerformanceGroupSeeder}. */
    public static final int FIRST_FIXTURE_USER = 601;

    /** Request carrying each receiver's missing/duplicate check, so the results land in Gatling's stats. */
    public static final String DELIVERY_CHECK = "fanout-delivery-check";

    /** How often receivers hand buffered frames to the tracker. */
    private static final long TICK_MILLIS = 1000L;

    private StompFanoutScenario() {
    }

    /**
     * Builds the flow; all virtual users share {@code tracker}.
     */
    public static ScenarioBuilder fanout(DeliveryTracker tracker) {
        double sendStartSecond = PerformanceTestConfig.rampSeconds() + PerformanceTestConfig.fanoutSettleSeconds();
        double sendEndSecond = sendStartSecond + PerformanceTestConfig.steadySeconds();
        double drainEndSecond = sendEndSecond + PerformanceTestConfig.fanoutDrainSeconds();
        // Every user sends, so each one's mean interval spreads the total rate over all of them.
        long sendIntervalMillis = Math.round(
                PerformanceTestConfig.fanoutUsers() / PerformanceTestConfig.fanoutMessagesPerSec() * 1000);

        return scenario("stomp-fanout")
                .feed(StompChains.distinctUsersFrom(FIRST_FIXTURE_USER, PerformanceTestConfig.fanoutUsers()))
                .exec(ChatAppRequests.login())
                .exec(findFixtureGroup())
                .exec(StompChains.openSockJs())
                .exec(StompChains.connect())
                .exec(StompChains.subscribeGroupAndUpdates())
                .exitHereIfFailed()
                .exec(warmUp())
                .exitHereIfFailed()
                .exec(session -> {
                    tracker.registerReceiver(session.getLong("groupId"), session.getString("username"));
                    long firstSendAt = RunClock.atSecond(sendStartSecond)
                            + ThreadLocalRandom.current().nextLong(sendIntervalMillis);
                    return session.set("nextSendAt", firstSendAt)
                            .set("readyInWindow", now() < RunClock.atSecond(sendEndSecond));
                })
                .asLongAs(session -> now() < RunClock.atSecond(sendEndSecond)).on(
                        pause(session -> untilNextTick(Math.min(session.getLong("nextSendAt"),
                                RunClock.atSecond(sendEndSecond)))),
                        collect(tracker),
                        StompChains.heartbeatIfAsked(),
                        doIf(session -> now() >= session.getLong("nextSendAt")
                                && now() < RunClock.atSecond(sendEndSecond)).then(
                                sendTracked(tracker),
                                exec(session -> session.set("nextSendAt", session.getLong("nextSendAt")
                                        + Math.round(sendIntervalMillis * ThreadLocalRandom.current()
                                        .nextDouble(0.5, 1.5))))))
                .asLongAs(session -> now() < RunClock.atSecond(drainEndSecond)).on(
                        pause(session -> untilNextTick(RunClock.atSecond(drainEndSecond))),
                        collect(tracker))
                .exec(collect(tracker))
                .exec(deliveryCheck(tracker))
                .exec(StompChains.disconnect());
    }

    /**
     * Saves the user's fixture group as {@code groupId}, and its size class ({@code small}, {@code medium} or
     * {@code large}, from the name {@code Perf <class> <n>}) as {@code groupClass}.
     */
    private static ChainBuilder findFixtureGroup() {
        String fixtureGroup = "[?starts_with(name, 'Perf ')] | [0]";
        return exec(http("groups-list")
                .get("/api/groups")
                .check(
                        status().is(200),
                        jmesPath(fixtureGroup + ".id").saveAs("groupId"),
                        jmesPath(fixtureGroup + ".name").saveAs("groupName")))
                .exec(session -> session.set("groupClass", session.getString("groupName").split(" ")[1]));
    }

    /**
     * Waits until the group subscription delivers, which the broker does not acknowledge. A lost first
     * message is retried once, and that checked retry decides whether the user fails. The wait is long on purpose:
     * resending while many users are still logging in adds load that delays the next broadcasts too.
     */
    private static ChainBuilder warmUp() {
        return exec(StompChains.awaitSubscriptionReady(1, StompChains.AWAIT_TIMEOUT))
                // A missed probe may have marked the session as failed.
                .exec(session -> session.markAsSucceeded())
                .doIf(session -> !session.contains(StompChains.SUBSCRIPTION_READY)).then(checkedWarmUp());
    }

    private static ChainBuilder checkedWarmUp() {
        return exec(session -> session.set("corrId", UUID.randomUUID().toString()))
                .exec(ws("stomp-send")
                        .sendText(StompOverSockJs.frame("SEND", messageBody("warmup "), "destination:/app/group.send"))
                        .await(StompChains.AWAIT_TIMEOUT).on(ws.checkTextMessage("stomp-warmup")
                                // The group broadcast, not the sidebar update that previews the same text.
                                .matching(regex("/topic/group\\.#{groupId}\\\\n.*corr=#{corrId}").exists())
                                .check(regex(StompOverSockJs.inboundCommand("MESSAGE")).exists())));
    }

    /**
     * Records and sends one tracked message without waiting: the sender's own copy reaches the tracker like every
     * other receiver's (see {@link DeliveryTracker} on why it cannot be awaited).
     */
    private static ChainBuilder sendTracked(DeliveryTracker tracker) {
        return exec(session -> {
            String corrId = UUID.randomUUID().toString();
            tracker.recordSend(corrId, session.getLong("groupId"), session.getString("groupClass"),
                    session.getString("username"));
            return session.set("corrId", corrId);
        }).exec(ws("fanout-send").sendText(StompOverSockJs.frame("SEND", messageBody(""),
                "destination:/app/group.send")));
    }

    /**
     * Returns the group message body for {@code corrId}, tagged with the run id.
     */
    private static String messageBody(String tag) {
        return "{\"groupId\":#{groupId},\"content\":\"gatling run=" + StompChains.RUN_ID + " " + tag
                + "corr=#{corrId}\"}";
    }

    /**
     * Hands the frames no check consumed to the tracker.
     */
    private static ChainBuilder collect(DeliveryTracker tracker) {
        return exec(ws.processUnmatchedMessages((messages, session) -> {
            String username = session.getString("username");
            for (WsInboundMessage message : messages) {
                if (message instanceof WsInboundMessage.Text text) {
                    tracker.recordInbound(username, text.message(), text.timestamp());
                }
            }
            return session;
        }));
    }

    /**
     * Fails for a receiver that missed or got duplicate tracked messages, or whose receive latency p95 was 1 s or
     * more (the starter send-to-receive SLO, per receiver). Also fails when there was nothing to measure: the
     * receiver's setup outlasted the sending window, or no user sent a tracked message.
     */
    private static ChainBuilder deliveryCheck(DeliveryTracker tracker) {
        return exec(http(DELIVERY_CHECK)
                .get("/api/auth/check")
                .check(
                        status().transformWithSession((status, session) -> session.getBoolean("readyInWindow")).is(true)
                                .name("ready before the sending window ended"),
                        status().transform(status -> tracker.sentCount()).gt(0)
                                .name("tracked messages sent"),
                        status().transformWithSession((status, session) -> tracker.missingFor(
                                session.getString("username"), session.getLong("groupId"))).is(0)
                                .name("missing messages"),
                        status().transformWithSession((status, session) -> tracker.duplicatesFor(
                                session.getString("username"))).is(0)
                                .name("duplicate messages"),
                        status().transformWithSession((status, session) -> tracker.p95LatencyFor(
                                session.getString("username"))).lt(1000L)
                                .name("receive latency p95 ms")));
    }

    private static Duration untilNextTick(long deadlineMillis) {
        return Duration.ofMillis(Math.clamp(deadlineMillis - now(), 0, TICK_MILLIS));
    }

    private static long now() {
        return System.currentTimeMillis();
    }
}
