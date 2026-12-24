package com.hello.chatapp.service;

import com.hello.chatapp.constant.MessageType;
import com.hello.chatapp.dto.GroupSummaryUpdate;
import com.hello.chatapp.dto.MessageResponse;
import com.hello.chatapp.entity.Group;
import com.hello.chatapp.entity.Message;
import com.hello.chatapp.util.AfterCommit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Publishes membership-driven realtime updates after the surrounding DB transaction commits.
 * <p>
 * Delivers:
 * <ul>
 * <li>structured {@code SYSTEM} {@link MessageResponse} to {@code /topic/group.{groupId}}</li>
 * <li>sidebar {@link GroupSummaryUpdate} fan-out to remaining members</li>
 * <li>optional immediate {@code removed} personal update for a kicked/banned/leaving user</li>
 * </ul>
 * Before any of these, a kicked, banned or leaving user's subscriptions to the group topic are ended on every
 * instance, so a client that does not unsubscribe stops receiving the group's messages.
 */
@Service
public class GroupMembershipRealtimePublisher {

    private static final Logger logger = LoggerFactory.getLogger(GroupMembershipRealtimePublisher.class);

    private final RealtimeMessageDeliveryService realtimeMessageDeliveryService;
    private final GroupSummaryUpdatePublisher groupSummaryUpdatePublisher;
    private final GroupSubscriptionRevocationService groupSubscriptionRevocationService;

    public GroupMembershipRealtimePublisher(
            RealtimeMessageDeliveryService realtimeMessageDeliveryService,
            GroupSummaryUpdatePublisher groupSummaryUpdatePublisher,
            GroupSubscriptionRevocationService groupSubscriptionRevocationService) {
        this.realtimeMessageDeliveryService = realtimeMessageDeliveryService;
        this.groupSummaryUpdatePublisher = groupSummaryUpdatePublisher;
        this.groupSubscriptionRevocationService = groupSubscriptionRevocationService;
    }

    /**
     * After commit: publish the system chat line and a sidebar summary for remaining members.
     *
     * @param removedUsername when non-null, also sends {@link GroupSummaryUpdate#removed(Long)}
     *        to that user so their sidebar drops the group
     */
    public void publishMembershipChange(Group group, Message systemMessage, String latestPreview, String removedUsername) {
        publishMembershipChange(group, systemMessage, latestPreview, removedUsername, Map.of());
    }

    /**
     * After commit: publish the system chat line, a sidebar summary for remaining members, and
     * optional immediate personal updates for affected users (for example refreshed role access).
     *
     * @param removedUsername when non-null, first ends that user's group subscriptions on every instance, then sends
     *        {@link GroupSummaryUpdate#removed(Long)} to that user after any other personal update so removal wins
     * @param personalUpdates immediate personal-topic updates keyed by username; used for
     *        role/permission refreshes that should not wait for the buffered group fan-out
     */
    public void publishMembershipChange(
            Group group,
            Message systemMessage,
            String latestPreview,
            String removedUsername,
            Map<String, GroupSummaryUpdate> personalUpdates) {
        Group safeGroup = Objects.requireNonNull(group, "group must not be null");
        Message safeMessage = Objects.requireNonNull(systemMessage, "systemMessage must not be null");
        String safePreview = Objects.requireNonNull(latestPreview, "latestPreview must not be null");
        Map<String, GroupSummaryUpdate> safePersonalUpdates = personalUpdates == null ? Map.of() : Map.copyOf(personalUpdates);
        Long groupId = Objects.requireNonNull(safeGroup.getId(), "group.id must not be null");
        if (!Objects.equals(safeMessage.getMessageType(), MessageType.SYSTEM)) {
            throw new IllegalArgumentException("systemMessage must be a SYSTEM message");
        }

        AfterCommit.run(() -> {
            // End the removed user's subscriptions first, so they do not receive even the removal's system line.
            if (removedUsername != null && !removedUsername.isBlank()) {
                groupSubscriptionRevocationService.revoke(groupId, removedUsername);
            }

            MessageResponse response = Objects.requireNonNull(MessageResponse.fromMessage(safeMessage));
            realtimeMessageDeliveryService.publishToGroup(groupId, response);
            logger.debug("[publishMembershipChange] Published membership system message to group topic, groupId={}, messageId={}",
                    groupId, safeMessage.getId());

            // Send to all group members: used by FE to update sidebar latest preview ("Member removed", etc.)
            GroupSummaryUpdate membershipChangeUpdate = GroupSummaryUpdate.forSystemEvent(
                    groupId, safeGroup.getName(), safePreview, safeMessage.getTimestamp());
            groupSummaryUpdatePublisher.publishToGroupMembers(groupId, membershipChangeUpdate);

            Map<String, GroupSummaryUpdate> immediatePersonalUpdates = new LinkedHashMap<>();
            immediatePersonalUpdates.putAll(safePersonalUpdates);

            // Send to the removed user: used by FE to drop that group from their sidebar.
            // After kick/ban/leave, the target is already gone from group_participants, so the member fan-out never
            // includes them. Without publishToUser(removed), their sidebar would keep the group until refresh.
            if (removedUsername != null && !removedUsername.isBlank()) {
                immediatePersonalUpdates.put(removedUsername, GroupSummaryUpdate.removed(groupId));
            }

            for (Map.Entry<String, GroupSummaryUpdate> entry : immediatePersonalUpdates.entrySet()) {
                String username = entry.getKey();
                GroupSummaryUpdate personalUpdate = entry.getValue();
                if (username == null || username.isBlank() || personalUpdate == null) {
                    continue;
                }
                groupSummaryUpdatePublisher.publishToUser(username, personalUpdate);
                logger.debug("[publishToUser] Delivered personal group summary update to user={}, message={}",
                        username, personalUpdate);
            }
        }, "Failed to publish membership realtime update after commit");
    }
}
