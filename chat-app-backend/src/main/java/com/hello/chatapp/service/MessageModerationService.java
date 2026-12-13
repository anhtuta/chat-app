package com.hello.chatapp.service;

import com.hello.chatapp.dto.MessageResponse;
import com.hello.chatapp.dto.MessageResponseMapper;
import com.hello.chatapp.entity.Message;
import com.hello.chatapp.entity.MessageEditHistory;
import com.hello.chatapp.entity.User;
import com.hello.chatapp.exception.BadRequestException;
import com.hello.chatapp.exception.NotFoundException;
import com.hello.chatapp.repository.MessageEditHistoryRepository;
import com.hello.chatapp.repository.MessageRepository;
import com.hello.chatapp.util.AfterCommit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Edit and soft-delete for chat messages. Group mutations lock the actor’s participant row
 * before auth so kick/ban/demote/leave cannot race the write (see {@code docs/records/bugs/23_MESSAGE_MODERATION_MEMBERSHIP_AUTH_RACE.md}).
 * <p>
 * The write runs in an explicit transaction and the group preview is refreshed after it returns, so a request never
 * holds one database connection while waiting for another (see {@code docs/records/bugs/45_AFTER_COMMIT_DATABASE_WRITES.md}).
 */
@Service
public class MessageModerationService {

    private final MessageRepository messageRepository;
    private final MessageEditHistoryRepository messageEditHistoryRepository;
    private final GroupAuthorizationService groupAuthorizationService;
    private final GroupMembershipService groupMembershipService;
    private final MessageResponseMapper messageResponseMapper;
    private final MessageService messageService;
    private final TransactionTemplate transactionTemplate;

    public MessageModerationService(
            MessageRepository messageRepository,
            MessageEditHistoryRepository messageEditHistoryRepository,
            GroupAuthorizationService groupAuthorizationService,
            GroupMembershipService groupMembershipService,
            MessageResponseMapper messageResponseMapper,
            MessageService messageService,
            TransactionTemplate transactionTemplate) {
        this.messageRepository = messageRepository;
        this.messageEditHistoryRepository = messageEditHistoryRepository;
        this.groupAuthorizationService = groupAuthorizationService;
        this.groupMembershipService = groupMembershipService;
        this.messageResponseMapper = messageResponseMapper;
        this.messageService = messageService;
        this.transactionTemplate = transactionTemplate;
    }

    /**
     * Replaces the content of a message, records the previous content and refreshes the group preview.
     */
    public MessageResponse editMessage(User actor, Long messageId, String content) {
        return moderateThenRefreshSummary(() -> applyEdit(actor, messageId, content));
    }

    /**
     * Soft-deletes a message and refreshes the group preview.
     */
    public MessageResponse deleteMessage(User actor, Long messageId) {
        return moderateThenRefreshSummary(() -> applyDelete(actor, messageId));
    }

    /**
     * Commits {@code moderation}, then refreshes the group preview.
     */
    private MessageResponse moderateThenRefreshSummary(Supplier<Moderated> moderation) {
        Moderated moderated = Objects.requireNonNull(transactionTemplate.execute(status -> moderation.get()));
        refreshGroupSummaryIfNeeded(moderated.message());
        return moderated.response();
    }

    /**
     * Applies an edit. Must run inside a transaction.
     */
    private Moderated applyEdit(User actor, Long messageId, String content) {
        Message message = loadMessage(messageId);
        lockActorParticipantIfNeeded(actor, message);
        groupAuthorizationService.requireCanEditMessage(actor, message);
        if (message.getDeletedAt() != null) {
            throw new BadRequestException("Deleted messages cannot be edited");
        }

        String normalizedContent = normalizeContent(content);
        if (Objects.equals(message.getContent(), normalizedContent)) {
            throw new BadRequestException("Message content is unchanged");
        }

        MessageEditHistory editHistory = new MessageEditHistory();
        editHistory.setMessage(message);
        editHistory.setOldContent(message.getContent());
        editHistory.setUpdatedBy(actor);
        messageEditHistoryRepository.save(editHistory);

        message.setContent(normalizedContent);
        message.setUpdatedBy(actor);
        message.setUpdatedAt(Instant.now());

        Message savedMessage = messageRepository.save(message);
        // Map inside the transaction, while lazy user/group/etc. can still be loaded.
        return new Moderated(savedMessage, messageResponseMapper.toResponse(savedMessage));
    }

    /**
     * Applies a soft delete. Must run inside a transaction.
     */
    private Moderated applyDelete(User actor, Long messageId) {
        Message message = loadMessage(messageId);
        lockActorParticipantIfNeeded(actor, message);
        groupAuthorizationService.requireCanDeleteMessage(actor, message);
        if (message.getDeletedAt() != null) {
            throw new BadRequestException("Message is already deleted");
        }

        message.setDeletedBy(actor);
        message.setDeletedAt(Instant.now());

        Message savedMessage = messageRepository.save(message);
        return new Moderated(savedMessage, messageResponseMapper.toResponse(savedMessage));
    }

    private Message loadMessage(Long messageId) {
        Long safeMessageId = Objects.requireNonNull(messageId, "messageId must not be null");
        return messageRepository.findWithMediaById(safeMessageId)
                .orElseThrow(() -> new NotFoundException("Message with id " + safeMessageId + " not found"));
    }

    /**
     * Serializes this actor’s group edit/delete with kick/ban/leave/demote of the same member.
     * Public messages have no participant row — skip.
     */
    private void lockActorParticipantIfNeeded(User actor, Message message) {
        if (message.getGroup() == null || message.getGroup().getId() == null) {
            return;
        }
        User safeActor = Objects.requireNonNull(actor, "actor must not be null");
        groupMembershipService.lockActorParticipantForModeration(
                message.getGroup().getId(),
                safeActor.getId());
    }

    private String normalizeContent(String content) {
        String normalizedContent = Objects.requireNonNull(content, "content must not be null").trim();
        if (normalizedContent.isEmpty()) {
            throw new BadRequestException("content is required");
        }
        return normalizedContent;
    }

    /**
     * Refreshes the group sidebar preview once the moderation has committed, so the moderating transaction never
     * {@code UPDATE}s {@code groups} while holding the participant row lock (that lock order deadlocks with
     * kick/ban/leave). A failed refresh is logged and does not fail the committed moderation.
     */
    private void refreshGroupSummaryIfNeeded(Message message) {
        if (message.getGroup() == null || message.getGroup().getId() == null) {
            return;
        }
        Long groupId = message.getGroup().getId();
        Long messageId = Objects.requireNonNull(message.getId(), "message id must not be null");
        AfterCommit.run(
                () -> messageService.refreshGroupLatestMessage(groupId, messageId),
                "Failed to refresh group latest-message after moderation");
    }

    /**
     * A committed moderation: the saved message and the response to return.
     */
    private record Moderated(Message message, MessageResponse response) {
    }
}
