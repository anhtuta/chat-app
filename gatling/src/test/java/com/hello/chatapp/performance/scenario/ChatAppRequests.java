package com.hello.chatapp.performance.scenario;

import com.hello.chatapp.performance.config.PerformanceTestConfig;
import com.hello.chatapp.performance.util.JsonStrings;
import io.gatling.javaapi.core.ChainBuilder;
import io.gatling.javaapi.core.CheckBuilder;
import io.gatling.javaapi.http.HttpProtocolBuilder;

import static io.gatling.javaapi.core.CoreDsl.StringBody;
import static io.gatling.javaapi.core.CoreDsl.exec;
import static io.gatling.javaapi.core.CoreDsl.jsonPath;
import static io.gatling.javaapi.http.HttpDsl.http;
import static io.gatling.javaapi.http.HttpDsl.status;

/**
 * Request building blocks shared by the HTTP scenarios.
 *
 * <p>Each chain is one request with its checks. Session values they rely on:
 * {@code username}/{@code password} from a feeder, {@code groupId} saved by
 * {@link #listGroups()}, and the history cursor saved by the history requests.
 */
public final class ChatAppRequests {

    /** Session key holding the number of messages in the last history page. */
    public static final String HISTORY_PAGE_COUNT = "historyPageCount";

    /** Session key holding the id of the newest message in the latest history page. */
    public static final String LATEST_MESSAGE_ID = "latestMessageId";

    private ChatAppRequests() {
    }

    /**
     * Shared HTTP and WebSocket protocol setup for the simulations.
     */
    public static HttpProtocolBuilder httpProtocol() {
        return http
                .baseUrl(PerformanceTestConfig.baseUrl())
                .wsBaseUrl(PerformanceTestConfig.wsBaseUrl())
                .acceptHeader("application/json")
                .contentTypeHeader("application/json")
                .userAgentHeader("chat-app-gatling");
    }

    /**
     * Logs in with the feeder's {@code username} and {@code password}; the session cookie is kept by Gatling.
     */
    public static ChainBuilder login() {
        return exec(http("auth-login")
                .post("/api/auth/login")
                // Built in code, not EL, so quotes or backslashes in the credentials stay valid JSON.
                .body(StringBody(session -> "{\"username\":\"" + JsonStrings.escape(session.getString("username"))
                        + "\",\"password\":\"" + JsonStrings.escape(session.getString("password")) + "\"}"))
                .check(status().is(200)));
    }

    /**
     * Verifies the session cookie from {@link #login()} is reused.
     */
    public static ChainBuilder checkSession() {
        return exec(http("auth-check")
                .get("/api/auth/check")
                // The endpoint returns 200 even without a session, so check the body.
                .check(status().is(200), jsonPath("$.authenticated").ofBoolean().is(true)));
    }

    /**
     * Loads the user's groups and saves a random group that has messages as {@code groupId}.
     */
    public static ChainBuilder listGroups() {
        return exec(http("groups-list")
                .get("/api/groups")
                .check(
                        status().is(200),
                        jsonPath("$[?(@.latestMessageAt != null)].id").findRandom().saveAs("groupId")));
    }

    /**
     * Loads the details of {@code groupId}, as the group details dialog does.
     */
    public static ChainBuilder groupDetails() {
        return exec(http("group-details")
                .get("/api/groups/#{groupId}")
                .check(status().is(200)));
    }

    /**
     * Loads the latest history page of {@code groupId}, saves the cursor for older pages
     * and the newest message id as {@code latestMessageId}.
     */
    public static ChainBuilder latestHistoryPage() {
        return exec(http("history-latest-page")
                .get("/api/messages/groups/#{groupId}")
                .queryParam("size", PerformanceTestConfig.historyPageSize())
                .check(historyPageChecks())
                // Oldest first, so the last element is the newest message.
                .check(jsonPath("$[-1:].id").optional().saveAs(LATEST_MESSAGE_ID)));
    }

    /**
     * Marks {@code groupId} as read up to {@code latestMessageId}, as the frontend does after opening a chat.
     */
    public static ChainBuilder markGroupRead() {
        return exec(http("mark-read")
                .post("/api/groups/#{groupId}/read")
                .body(StringBody("{\"lastReadMessageId\":#{latestMessageId}}"))
                .check(status().is(200)));
    }

    /**
     * Loads the page before the saved cursor and moves the cursor to the oldest message of that page.
     */
    public static ChainBuilder olderHistoryPage() {
        return exec(http("history-older-page")
                .get("/api/messages/groups/#{groupId}")
                .queryParam("size", PerformanceTestConfig.historyPageSize())
                .queryParam("beforeTimestamp", "#{beforeTimestamp}")
                .queryParam("beforeId", "#{beforeId}")
                .check(historyPageChecks()));
    }

    /**
     * Pages are returned oldest first, so the first element is the cursor for the next older page.
     */
    private static CheckBuilder[] historyPageChecks() {
        return new CheckBuilder[] {
                status().is(200),
                jsonPath("$[*]").count().saveAs(HISTORY_PAGE_COUNT),
                jsonPath("$[0].id").optional().saveAs("beforeId"),
                jsonPath("$[0].timestamp").optional().saveAs("beforeTimestamp")
        };
    }
}
