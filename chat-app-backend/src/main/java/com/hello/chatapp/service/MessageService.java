package com.hello.chatapp.service;

import com.hello.chatapp.constant.SystemEventType;
import com.hello.chatapp.constant.MessageType;
import com.hello.chatapp.dto.GroupSummaryUpdate;
import com.hello.chatapp.entity.Group;
import com.hello.chatapp.entity.Message;
import com.hello.chatapp.entity.MessageMedia;
import com.hello.chatapp.entity.User;
import com.hello.chatapp.exception.NotFoundException;
import com.hello.chatapp.model.SystemEventPayload;
import com.hello.chatapp.repository.GroupRepository;
import com.hello.chatapp.repository.MessageRepository;
import jakarta.persistence.EntityManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.List;

/**
 * Persists chat messages, structured system events, and group latest-message previews.
 */
@Service
public class MessageService {

    private static final Logger logger = LoggerFactory.getLogger(MessageService.class);
    private static final int LATEST_MESSAGE_MAX_LENGTH = 255;

    private final MessageRepository messageRepository;
    private final GroupRepository groupRepository;
    private final EntityManager entityManager;

    public MessageService(
            MessageRepository messageRepository,
            GroupRepository groupRepository,
            EntityManager entityManager) {
        this.messageRepository = messageRepository;
        this.groupRepository = groupRepository;
        this.entityManager = entityManager;
    }

    @Transactional
    public Message savePublicMessage(User user, String content) {
        Objects.requireNonNull(user.getId());

        Message message = new Message(user, content);
        message.setGroup(null);
        return messageRepository.save(message);
    }

    @Transactional
    public Message savePublicMediaMessage(User user, MessageType messageType, List<MessageMedia> attachments) {
        Objects.requireNonNull(user.getId());
        Message message = new Message();
        message.setUser(user);
        message.setGroup(null);
        message.setMessageType(messageType);
        message.setContent(null);
        attachMedia(message, attachments);
        return messageRepository.save(message);
    }

    /**
     * Saves a new message to the database and updates the group's latest message summary.
     * It will modify both messages and groups tables.
     * How it works:
     * 1. Load the group to ensure it exists and to attach a managed entity to the message.
     * 2. Save the new message to the database.
     * 3. Try a compare-and-set update on group summary fields.
     * 4. If compare-and-set doesn't update any row, another concurrent transaction already wrote a newer latest message.
     *
     * This avoids a pessimistic lock on the group row while still preventing stale summary updates.
     */
    @Transactional
    public Message saveGroupMessage(Group group, User user, String content) {
        Long groupId = Objects.requireNonNull(group.getId());
        Objects.requireNonNull(user.getId());
        Group existingGroup = groupRepository.findById(groupId)
                .orElseThrow(() -> new NotFoundException("Group with id " + groupId + " not found"));

        Message message = new Message(user, content);
        message.setGroup(existingGroup);

        Message savedMessage = messageRepository.saveAndFlush(message);

        // Sleep is intentionally kept for demo timing to simulate a slower request.
        try {
            logger.debug("Saved message for group {}, sleeping to simulate long request...", groupId);
            Thread.sleep(200);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        // TODO remove the sleep

        int rowsUpdated = groupRepository.updateLatestMessageIfNewer(
                groupId,
                buildLatestMessagePreview(savedMessage.getContent()),
                savedMessage.getUser().getUsername(),
                savedMessage.getTimestamp(),
                Objects.requireNonNull(savedMessage.getId()));

        if (rowsUpdated == 0) {
            logger.debug("Skipped latest-message update for group {} because a newer/equal latest message already exists",
                    groupId);
        }

        return savedMessage;
    }

    @Transactional
    public Message saveGroupMediaMessage(Group group, User user, MessageType messageType, List<MessageMedia> attachments) {
        Long groupId = Objects.requireNonNull(group.getId());
        Objects.requireNonNull(user.getId());
        Group existingGroup = groupRepository.findById(groupId)
                .orElseThrow(() -> new NotFoundException("Group with id " + groupId + " not found"));

        Message message = new Message();
        message.setUser(user);
        message.setGroup(existingGroup);
        message.setMessageType(messageType);
        message.setContent(null);
        attachMedia(message, attachments);

        Message savedMessage = messageRepository.saveAndFlush(message);

        // Sleep is intentionally kept for demo timing to simulate a slower request.
        try {
            logger.debug("Saved media message for group {}, sleeping to simulate long request...", groupId);
            Thread.sleep(200);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        // TODO remove the sleep

        int rowsUpdated = groupRepository.updateLatestMessageIfNewer(
                groupId,
                buildLatestMessagePreview(savedMessage),
                savedMessage.getUser().getUsername(),
                savedMessage.getTimestamp(),
                Objects.requireNonNull(savedMessage.getId()));

        if (rowsUpdated == 0) {
            logger.debug("Skipped latest-message update for group {} because a newer/equal latest message already exists",
                    groupId);
        }

        return savedMessage;
    }

    @Transactional
    public Message saveGroupSystemMessage(
            Group group,
            User subjectUser,
            User actor,
            SystemEventType eventType) {
        return saveGroupSystemMessage(group, subjectUser, actor, eventType, null);
    }

    /**
     * Persists a structured {@code SYSTEM} message. Optional {@code subjectNames} become
     * {@code system_event_payload.subjectNames} for a batch add.
     */
    @Transactional
    public Message saveGroupSystemMessage(
            Group group,
            User subjectUser,
            User actor,
            SystemEventType eventType,
            List<String> subjectNames) {
        Long groupId = Objects.requireNonNull(group.getId());
        SystemEventType safeEventType = Objects.requireNonNull(eventType, "eventType must not be null");
        Group existingGroup = groupRepository.findById(groupId)
                .orElseThrow(() -> new NotFoundException("Group with id " + groupId + " not found"));

        Message message = new Message();
        message.setUser(Objects.requireNonNull(subjectUser, "subjectUser must not be null"));
        message.setUpdatedBy(actor);
        message.setGroup(existingGroup);
        message.setMessageType(MessageType.SYSTEM);
        message.setContent(safeEventType.name());
        message.setSystemEventPayload(SystemEventPayload.ofSubjectNames(subjectNames));

        Message savedMessage = messageRepository.saveAndFlush(message);
        updateLatestMessageSummary(
                groupId,
                safeEventType.latestPreview(),
                "System",
                savedMessage.getTimestamp(),
                Objects.requireNonNull(savedMessage.getId()));
        return savedMessage;
    }

    public static String buildLatestMessagePreview(String content) {
        if (content == null) {
            return null;
        }
        String normalized = content.trim();
        if (normalized.length() <= LATEST_MESSAGE_MAX_LENGTH) {
            return normalized;
        }
        return normalized.substring(0, LATEST_MESSAGE_MAX_LENGTH);
    }

    public static String buildLatestMessagePreview(Message message) {
        if (message == null) {
            return null;
        }
        if (message.getDeletedAt() != null) {
            return "Message deleted";
        }
        MessageType messageType = message.getMessageType();
        if (messageType == null || messageType == MessageType.TEXT || messageType == MessageType.SYSTEM) {
            return buildLatestMessagePreview(message.getContent());
        }

        return switch (messageType) {
            case IMAGE -> message.getAttachments().size() > 1 ? "Photos" : "Photo";
            case VIDEO -> "Video";
            case AUDIO -> "Audio";
            case FILE -> message.getAttachments().isEmpty()
                    ? "File"
                    : buildLatestMessagePreview(message.getAttachments().getFirst().getOriginalFilename());
            default -> buildLatestMessagePreview(message.getContent());
        };
    }

    /**
     * Recomputes and persists {@code groups.latest_message*} after a group message edit/delete.
     * <p>
     * Only updates when {@code moderatedMessageId} is still the group's chronologically latest row
     * (soft-delete keeps that row in place, so a deleted latest message still matches). Writes use
     * {@code updateLatestMessageIfNotStale} so a concurrent newer send cannot be overwritten.
     * <p>
     * Publishes nothing itself: the caller sends the returned update once this transaction has committed.
     * See {@code docs/records/tasks/05_GROUP_LATEST_MESSAGE_UPDATE_STRATEGY.md}.
     * <p>
     * Locks the group row before reading, so overlapping refreshes run one at a time and an earlier edit cannot
     * write its text over a later delete.
     * <p>
     * Needs {@code REQUIRES_NEW}: when called from an after-commit callback, the finished transaction is
     * still bound to the thread and a joined update has no transaction to run in.
     *
     * @param groupId group whose denormalized latest-message fields may need a rewrite
     * @param moderatedMessageId id of the message that was just edited or soft-deleted
     * @return the sidebar update for the new preview, or empty when the preview did not change
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Optional<GroupSummaryUpdate> refreshGroupLatestMessage(Long groupId, Long moderatedMessageId) {
        Long safeGroupId = Objects.requireNonNull(groupId, "groupId must not be null");
        Long safeModeratedMessageId = Objects.requireNonNull(moderatedMessageId, "moderatedMessageId must not be null");

        // Guard: group must still exist (e.g. not removed between moderation save and refresh).
        // The row lock also serializes concurrent refreshes of this group.
        if (groupRepository.findByIdForUpdate(safeGroupId).isEmpty()) {
            throw new NotFoundException("Group with id " + safeGroupId + " not found");
        }

        // Chronological latest row for this group (soft-deleted messages are still included).
        Optional<Message> latestMessage = messageRepository.findTopByGroup_IdOrderByTimestampDescIdDesc(safeGroupId);

        // Rare: no messages left. Clear denormalized fields only if the table is still empty
        // (conditional UPDATE avoids wiping a summary written by a concurrent send).
        if (latestMessage.isEmpty()) {
            int cleared = groupRepository.clearLatestMessageIfEmpty(safeGroupId);
            if (cleared == 0) {
                logger.debug(
                        "Skipped clearing latest-message for group {} because messages appeared concurrently",
                        safeGroupId);
            }
            return Optional.empty();
        }

        Message latest = latestMessage.get();
        Long latestId = Objects.requireNonNull(latest.getId(), "latest message id must not be null");

        // Early exit: editing/deleting an older message cannot change the sidebar preview.
        // Soft-delete of the latest message still matches here (same row, new "Message deleted" preview).
        if (!safeModeratedMessageId.equals(latestId)) {
            logger.debug(
                    "Skipped latest-message refresh for group {}: moderatedMessageId={} is not latestMessageId={}",
                    safeGroupId, safeModeratedMessageId, latestId);
            return Optional.empty();
        }

        // Open-in-view keeps one persistence context per request, so the query above can return a copy
        // that was loaded before the lock. Reload it from the database.
        entityManager.refresh(latest);

        // Build the preview/sender for the (still) latest row — edited text or "Message deleted".
        String preview = buildLatestMessagePreview(latest);
        String sender = latest.getMessageType() == MessageType.SYSTEM ? "System" : latest.getUser().getUsername();

        // CAS write: allow same-id preview rewrite (<=), but do not overwrite a newer concurrent send.
        int rowsUpdated = groupRepository.updateLatestMessageIfNotStale(
                safeGroupId, preview, sender, latest.getTimestamp(), latestId);
        if (rowsUpdated == 0) {
            logger.debug(
                    "Skipped latest-message refresh for group {} because a newer latest message already exists",
                    safeGroupId);
            return Optional.empty();
        }
        // Same values as stored above. fromMessage would send the username for a SYSTEM message.
        return Optional.of(GroupSummaryUpdate.builder()
                .groupId(safeGroupId)
                .latestMessage(preview)
                .latestMessageSender(sender)
                .latestMessageAt(latest.getTimestamp())
                .build());
    }

    private void updateLatestMessageSummary(
            Long groupId,
            String latestMessagePreview,
            String latestMessageSender,
            Instant latestMessageAt,
            Long messageId) {
        int rowsUpdated = groupRepository.updateLatestMessageIfNewer(
                groupId,
                latestMessagePreview,
                latestMessageSender,
                latestMessageAt,
                messageId);

        if (rowsUpdated == 0) {
            logger.debug("Skipped latest-message update for group {} because a newer/equal latest message already exists",
                    groupId);
        }
    }

    private void attachMedia(Message message, List<MessageMedia> attachments) {
        if (attachments == null) {
            return;
        }
        for (MessageMedia attachment : attachments) {
            message.addAttachment(attachment);
        }
    }
}
