package com.hello.chatapp.service;

import com.hello.chatapp.config.CustomRabbitMQBrokerHandler;
import com.hello.chatapp.dto.GroupSummaryUpdate;
import com.hello.chatapp.repository.GroupParticipantRepository;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.lang.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ScheduledFuture;

/**
 * Debounces group-summary fan-out per {@code groupId}.
 * <p>
 * Buffering is per-group, not global: each group keeps its own {@code latestUpdate} and flush
 * timer. {@link #GROUP_SUMMARY_BUFFER_INTERVAL} is measured from the first update in a burst for
 * that group only. Groups do not share flush timestamps — e.g. group1 may flush at 10:01:04 while
 * group2 flushes at 10:01:05 if its first buffered update arrived at 10:01:02.
 * See more in spring.md.
 */
@Service
public class GroupSummaryUpdatePublisher {

    private static final Logger logger = LoggerFactory.getLogger(GroupSummaryUpdatePublisher.class);
    // todo is 3s enough? should we cache the member list in redis?
    /** Debounce delay applied independently per group after the first update in a burst. */
    private static final Duration GROUP_SUMMARY_BUFFER_INTERVAL = Duration.ofMillis(3000);

    private final GroupParticipantRepository groupParticipantRepository;
    private final SimpMessagingTemplate messagingTemplate;
    private final CustomRabbitMQBrokerHandler rabbitMQBrokerHandler;
    private final GroupUpdatesSubscriptionRegistry groupUpdatesSubscriptionRegistry;
    private final TaskScheduler groupSummaryUpdateScheduler;
    /** Per-group debounce state; map keys are not synchronized to a shared flush clock. */
    private final ConcurrentMap<Long, PendingGroupSummaryUpdate> pendingUpdates = new ConcurrentHashMap<>();

    public GroupSummaryUpdatePublisher(GroupParticipantRepository groupParticipantRepository,
            SimpMessagingTemplate messagingTemplate,
            CustomRabbitMQBrokerHandler rabbitMQBrokerHandler,
            GroupUpdatesSubscriptionRegistry groupUpdatesSubscriptionRegistry,
            @Qualifier("groupSummaryUpdateScheduler") TaskScheduler groupSummaryUpdateScheduler) {
        this.groupParticipantRepository = groupParticipantRepository;
        this.messagingTemplate = messagingTemplate;
        this.rabbitMQBrokerHandler = rabbitMQBrokerHandler;
        this.groupUpdatesSubscriptionRegistry = groupUpdatesSubscriptionRegistry;
        this.groupSummaryUpdateScheduler = groupSummaryUpdateScheduler;
    }

    /**
     * Using pendingUpdate as the lock gives per-group serialization:
     * - different groups run in parallel;
     * - only the same groupId is serialized.
     * (See spring.md for more details)
     */
    public void publishToGroupMembers(Long groupId, GroupSummaryUpdate update) {
        Long safeGroupId = Objects.requireNonNull(groupId);
        GroupSummaryUpdate safeUpdate = Objects.requireNonNull(update);

        PendingGroupSummaryUpdate pendingUpdate = pendingUpdates.computeIfAbsent(
                safeGroupId,
                ignored -> new PendingGroupSummaryUpdate());

        synchronized (pendingUpdate) {
            pendingUpdate.latestUpdate = merge(pendingUpdate.latestUpdate, safeUpdate);
            scheduleFlushIfAbsent(safeGroupId, pendingUpdate);
        }

        logger.trace(
                "[publishToGroupMembers] Buffered group summary update for groupId={} with bufferInterval={}ms, message={}",
                safeGroupId,
                GROUP_SUMMARY_BUFFER_INTERVAL.toMillis(),
                safeUpdate);
    }

    /**
     * Combines a buffered update with a newer one, field by field: the newer value wins, and a missing
     * value keeps the buffered one. A message update has no name, so it must not erase a buffered rename
     * (record b-51). The latest-message fields are the exception: they come from the update about the later
     * message, so an edit of the previous message that arrives late cannot hide a new message (record 15,
     * Task 12.4). Builds a new object because a flush may be sending {@code buffered} right now.
     * A new field in {@link GroupSummaryUpdate} must be added here.
     *
     * @param buffered update waiting for the flush; may be {@code null}
     * @param newer update that just arrived
     * @return the combined update
     */
    private static GroupSummaryUpdate merge(GroupSummaryUpdate buffered, GroupSummaryUpdate newer) {
        if (buffered == null) {
            return newer;
        }
        GroupSummaryUpdate preview = isAboutEarlierMessage(newer, buffered) ? buffered : newer;
        return GroupSummaryUpdate.builder()
                .groupId(newer.getGroupId())
                .name(newerOrBuffered(newer.getName(), buffered.getName()))
                .description(newerOrBuffered(newer.getDescription(), buffered.getDescription()))
                .latestMessage(newerOrBuffered(preview.getLatestMessage(), buffered.getLatestMessage()))
                .latestMessageSender(newerOrBuffered(preview.getLatestMessageSender(), buffered.getLatestMessageSender()))
                .latestMessageAt(newerOrBuffered(preview.getLatestMessageAt(), buffered.getLatestMessageAt()))
                .unreadCount(newerOrBuffered(newer.getUnreadCount(), buffered.getUnreadCount()))
                .currentUserRole(newerOrBuffered(newer.getCurrentUserRole(), buffered.getCurrentUserRole()))
                .currentUserPermissions(newerOrBuffered(
                        newer.getCurrentUserPermissions(), buffered.getCurrentUserPermissions()))
                .removed(newer.isRemoved())
                .build();
    }

    /**
     * Whether {@code newer} describes a message sent before the buffered one. Compares milliseconds, as the client
     * does: a timestamp read back from Postgres has lost the nanoseconds of the one published on send.
     */
    private static boolean isAboutEarlierMessage(GroupSummaryUpdate newer, GroupSummaryUpdate buffered) {
        return newer.getLatestMessageAt() != null
                && buffered.getLatestMessageAt() != null
                && newer.getLatestMessageAt().toEpochMilli() < buffered.getLatestMessageAt().toEpochMilli();
    }

    /** Returns {@code newer}, or {@code buffered} when {@code newer} is missing; both may be {@code null}. */
    private static <T> T newerOrBuffered(T newer, T buffered) {
        return newer != null ? newer : buffered;
    }

    /** Schedules one flush for this group; further updates before flush only coalesce into {@code latestUpdate}. */
    private void scheduleFlushIfAbsent(Long groupId, PendingGroupSummaryUpdate pendingUpdate) {
        if (pendingUpdate.scheduledFlush != null || pendingUpdate.latestUpdate == null) {
            return;
        }

        // Relative to this group's first update in the current burst, not a global tick.
        Instant flushAt = Objects.requireNonNull(Instant.now().plus(GROUP_SUMMARY_BUFFER_INTERVAL));
        pendingUpdate.scheduledFlush = groupSummaryUpdateScheduler.schedule(
                () -> flushGroupMembers(groupId, pendingUpdate),
                flushAt);
    }

    private void flushGroupMembers(Long groupId, PendingGroupSummaryUpdate pendingUpdate) {
        GroupSummaryUpdate updateToPublish;

        synchronized (pendingUpdate) {
            updateToPublish = pendingUpdate.latestUpdate;
            pendingUpdate.scheduledFlush = null;
        }

        if (updateToPublish == null) {
            pendingUpdates.remove(groupId, pendingUpdate);
            return;
        }

        try {
            List<String> usernames = groupParticipantRepository.findParticipantUsernamesByGroupId(groupId);
            int deliveredCount = 0;
            for (String username : usernames) {
                if (publishToUser(username, updateToPublish)) {
                    deliveredCount++;
                }
            }
            logger.debug(
                    "[flushGroupMembers] Flushed buffered group summary update to {}/{} subscribed users in groupId={}, message={}",
                    deliveredCount,
                    usernames.size(),
                    groupId,
                    updateToPublish);
        } catch (Exception e) {
            logger.error("Failed to flush buffered group summary update: groupId={}", groupId, e);
        } finally {
            synchronized (pendingUpdate) {
                boolean hasUnpublishedUpdate = pendingUpdate.latestUpdate != null
                        && !Objects.equals(pendingUpdate.latestUpdate, updateToPublish);
                if (hasUnpublishedUpdate) {
                    scheduleFlushIfAbsent(groupId, pendingUpdate);
                } else if (pendingUpdate.scheduledFlush == null) {
                    pendingUpdate.latestUpdate = null;
                    pendingUpdates.remove(groupId, pendingUpdate);
                }
            }
        }
    }

    /**
     * Delivers a personal group-summary update to one user.
     * This could be used in 2 cases:
     * 
     * 1. Immediately, no debounce. Used for membership removal so the target's sidebar clears without waiting on the
     * member-list fan-out buffer (called from GroupMembershipRealtimePublisher.publishMembershipChange).
     * 2. With delay and debounce. Used for flushing messages to the user (called from flushGroupMembers).
     * 
     * @return true if the update was delivered, false otherwise (user is offline)
     */
    public boolean publishToUser(String username, @NonNull GroupSummaryUpdate updateToPublish) {
        String safeUsername = Objects.requireNonNull(username, "username must not be null");

        // Check if the user is online on any instance
        if (!groupUpdatesSubscriptionRegistry.hasClusterSubscriber(safeUsername)) {
            return false;
        }

        String userScopedTopicDestination = "/topic/user." + safeUsername + ".group-updates";

        // Local delivery on current instance.
        // F-11 P-1b: Check if the user is online on this instance (current instance that runs this code)
        if (rabbitMQBrokerHandler.hasLocalSubscribers(userScopedTopicDestination)) {
            messagingTemplate.convertAndSend(userScopedTopicDestination, updateToPublish);
        }

        // Cross-instance delivery via RabbitMQ.
        rabbitMQBrokerHandler.publishToRabbitMQ(userScopedTopicDestination, updateToPublish);

        return true;
    }

    private static final class PendingGroupSummaryUpdate {
        private GroupSummaryUpdate latestUpdate;
        private ScheduledFuture<?> scheduledFlush;
    }
}
