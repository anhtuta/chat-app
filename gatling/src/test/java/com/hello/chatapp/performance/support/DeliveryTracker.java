package com.hello.chatapp.performance.support;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Counts, across all virtual users, which correlated group messages each receiver got.
 *
 * <p>Gatling checks see one virtual user at a time, so missing and duplicate deliveries are tallied here: senders
 * record each message before sending it, receivers feed in the SockJS frames they did not consume with a check. A
 * receiver, the sender included, is expected to get every message sent to its group after it {@linkplain
 * #registerReceiver registered}. Receive latency is measured from the send to the receiver's inbound timestamp.
 *
 * <p>Tracked messages must not be sent with a Gatling {@code await}: while a check waits, Gatling drops every
 * frame that does not match it instead of buffering it, so the receiver would lose other users' messages.
 */
public final class DeliveryTracker {

    private static final Pattern CORR = Pattern.compile("corr=([0-9a-f-]{36})");

    private final String runTag;
    private final ObjectMapper json = new ObjectMapper();
    /** groupId -> receiver -> registration time. */
    private final Map<Long, Map<String, Long>> receivers = new ConcurrentHashMap<>();
    /** corrId -> sent message. */
    private final Map<String, Sent> sent = new ConcurrentHashMap<>();
    /** receiver -> corrId -> times received. */
    private final Map<String, Map<String, Integer>> received = new ConcurrentHashMap<>();
    /** groupClass -> latency of each first delivery to a receiver. */
    private final Map<String, Queue<Long>> latencies = new ConcurrentHashMap<>();
    /** receiver -> latency of each first delivery to it. */
    private final Map<String, Queue<Long>> receiverLatencies = new ConcurrentHashMap<>();

    /**
     * @param runId only messages whose content starts with {@code gatling run=<runId> } are counted
     */
    public DeliveryTracker(String runId) {
        this.runTag = "gatling run=" + runId + " ";
    }

    /**
     * Marks {@code username} as subscribed to {@code groupId} from now on.
     */
    public void registerReceiver(long groupId, String username) {
        receivers.computeIfAbsent(groupId, id -> new ConcurrentHashMap<>()).put(username, System.currentTimeMillis());
    }

    /**
     * Records a message just before its SEND frame goes out.
     */
    public void recordSend(String corrId, long groupId, String groupClass, String sender) {
        sent.put(corrId, new Sent(groupId, groupClass, sender, System.currentTimeMillis()));
    }

    /**
     * Returns how many messages all users have sent.
     */
    public int sentCount() {
        return sent.size();
    }

    /**
     * Counts the tracked group messages in one inbound SockJS frame ({@code a[...]}) received by {@code receiver}.
     */
    public void recordInbound(String receiver, String sockJsText, long receivedAtMillis) {
        if (!sockJsText.startsWith("a[")) {
            return;
        }
        String[] stompFrames;
        try {
            stompFrames = json.readValue(sockJsText.substring(1), String[].class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Malformed SockJS frame: " + sockJsText, e);
        }
        for (String frame : stompFrames) {
            int bodyStart = frame.indexOf("\n\n");
            // Group updates also carry the message text as a preview, so only group broadcasts count.
            if (!frame.startsWith("MESSAGE\n") || bodyStart < 0
                    || !frame.substring(0, bodyStart).contains("\ndestination:/topic/group.")) {
                continue;
            }
            String body = frame.substring(bodyStart + 2);
            Matcher corr = CORR.matcher(body);
            if (!body.contains(runTag) || !corr.find()) {
                continue;
            }
            Sent message = sent.get(corr.group(1));
            // Untracked: warm-up messages.
            if (message == null) {
                continue;
            }
            int times = received.computeIfAbsent(receiver, r -> new ConcurrentHashMap<>())
                    .merge(corr.group(1), 1, Integer::sum);
            if (times == 1) {
                long latency = receivedAtMillis - message.sentAtMillis();
                latencies.computeIfAbsent(message.groupClass(), c -> new ConcurrentLinkedQueue<>()).add(latency);
                receiverLatencies.computeIfAbsent(receiver, r -> new ConcurrentLinkedQueue<>()).add(latency);
            }
        }
    }

    /**
     * Returns how many messages {@code receiver} should have received in {@code groupId} but did not.
     */
    public int missingFor(String receiver, long groupId) {
        Long registeredAt = receivers.getOrDefault(groupId, Map.of()).get(receiver);
        if (registeredAt == null) {
            return 0;
        }
        Map<String, Integer> got = received.getOrDefault(receiver, Map.of());
        int missing = 0;
        for (Map.Entry<String, Sent> entry : sent.entrySet()) {
            Sent message = entry.getValue();
            if (message.groupId() == groupId && message.sentAtMillis() >= registeredAt && !got.containsKey(entry.getKey())) {
                missing++;
            }
        }
        return missing;
    }

    /**
     * Returns how many extra copies of tracked messages {@code receiver} got.
     */
    public int duplicatesFor(String receiver) {
        return received.getOrDefault(receiver, Map.of()).values().stream().mapToInt(times -> times - 1).sum();
    }

    /**
     * Returns the 95th percentile of {@code receiver}'s receive latency in milliseconds, {@code 0} if it got nothing.
     */
    public long p95LatencyFor(String receiver) {
        return percentile(sorted(receiverLatencies.get(receiver)), 95);
    }

    /**
     * Returns per group class: messages sent, expected and delivered receptions, and receive latency percentiles.
     */
    public String summary() {
        Map<String, long[]> counts = new TreeMap<>();
        for (Map.Entry<String, Sent> entry : sent.entrySet()) {
            Sent message = entry.getValue();
            long[] c = counts.computeIfAbsent(message.groupClass(), k -> new long[3]);
            c[0]++;
            for (Map.Entry<String, Long> receiver : receivers.getOrDefault(message.groupId(), Map.of()).entrySet()) {
                if (message.sentAtMillis() >= receiver.getValue()) {
                    c[1]++;
                    if (received.getOrDefault(receiver.getKey(), Map.of()).containsKey(entry.getKey())) {
                        c[2]++;
                    }
                }
            }
        }
        StringBuilder out = new StringBuilder("Fanout delivery (every receiver, the sender included):\n");
        counts.forEach((groupClass, c) -> {
            List<Long> sorted = sorted(latencies.get(groupClass));
            out.append(String.format(
                    "  %-6s sent %d, expected %d, delivered %d, missing %d; latency ms p50 %d, p95 %d, p99 %d, max %d%n",
                    groupClass, c[0], c[1], c[2], c[1] - c[2],
                    percentile(sorted, 50), percentile(sorted, 95), percentile(sorted, 99), percentile(sorted, 100)));
        });
        int duplicates = received.keySet().stream().mapToInt(this::duplicatesFor).sum();
        return out.append("  duplicates ").append(duplicates).toString();
    }

    private static List<Long> sorted(Queue<Long> values) {
        List<Long> sorted = new ArrayList<>(values == null ? List.of() : values);
        Collections.sort(sorted);
        return sorted;
    }

    private static long percentile(List<Long> sorted, int percentile) {
        if (sorted.isEmpty()) {
            return 0;
        }
        int index = (int) Math.ceil(percentile / 100.0 * sorted.size()) - 1;
        return sorted.get(Math.max(index, 0));
    }

    /** A tracked message as recorded by its sender. */
    private record Sent(long groupId, String groupClass, String sender, long sentAtMillis) {
    }
}
