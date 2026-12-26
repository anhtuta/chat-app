package com.hello.chatapp.service;

import com.hello.chatapp.constant.MessageType;
import com.hello.chatapp.dto.GroupSummaryUpdate;
import com.hello.chatapp.entity.Group;
import com.hello.chatapp.entity.Message;
import com.hello.chatapp.entity.User;
import com.hello.chatapp.repository.GroupRepository;
import com.hello.chatapp.repository.MessageRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.notNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link MessageService}.
 */
@SuppressWarnings("null")
@ExtendWith(MockitoExtension.class)
class MessageServiceTest {

    @Mock
    private MessageRepository messageRepository;

    @Mock
    private GroupRepository groupRepository;

    @Mock
    private EntityManager entityManager;

    @InjectMocks
    private MessageService messageService;

    private Group group;
    private User user;

    /**
     * Builds the group and user shared by the tests.
     */
    @BeforeEach
    void setUp() {
        group = new Group();
        group.setId(10L);

        user = new User();
        user.setId(20L);
        user.setUsername("alice");
    }

    @Test
    void saveGroupMessage_updatesLatestFieldsFromSavedMessage() {
        Message savedMessage = buildMessage(100L, user, group, "hello world", Instant.now());
        Long groupId = Objects.requireNonNull(group.getId());

        when(groupRepository.findById(groupId)).thenReturn(Optional.of(group));
        when(messageRepository.saveAndFlush(notNull())).thenReturn(savedMessage);
        when(groupRepository.updateLatestMessageIfNewer(anyLong(), anyString(), anyString(), any(Instant.class), anyLong()))
                .thenReturn(1);

        Message result = messageService.saveGroupMessage(group, user, "hello world");

        assertThat(result).isSameAs(savedMessage);

        verify(groupRepository).updateLatestMessageIfNewer(
                eq(groupId),
                eq("hello world"),
                eq("alice"),
                eq(savedMessage.getTimestamp()),
                eq(100L));
    }

    @Test
    void savePublicMessage_persistsMessageWithNullGroup() {
        Message savedMessage = buildMessage(200L, user, null, "public", Instant.now());

        when(messageRepository.save(notNull())).thenReturn(savedMessage);

        Message result = messageService.savePublicMessage(user, "public");

        assertThat(result).isSameAs(savedMessage);
        assertThat(result.getGroup()).isNull();
    }

    /**
     * A deleted latest message gets the deleted preview, built after the group lock and a reload.
     */
    @Test
    void refreshGroupLatestMessage_usesDeletedPreviewForDeletedLatestMessage() {
        Message deletedMessage = buildMessage(300L, user, group, "secret", Instant.now());
        deletedMessage.setDeletedAt(Instant.now());
        Long groupId = Objects.requireNonNull(group.getId());

        when(groupRepository.findByIdForUpdate(groupId)).thenReturn(Optional.of(group));
        when(messageRepository.findTopByGroup_IdOrderByTimestampDescIdDesc(groupId)).thenReturn(Optional.of(deletedMessage));
        when(groupRepository.updateLatestMessageIfNotStale(
                eq(groupId),
                eq("Message deleted"),
                eq("alice"),
                eq(deletedMessage.getTimestamp()),
                eq(300L))).thenReturn(1);

        Optional<GroupSummaryUpdate> update = messageService.refreshGroupLatestMessage(groupId, 300L);

        assertThat(update).contains(
                GroupSummaryUpdate.fromMessage(groupId, deletedMessage, "Message deleted"));

        // The group lock must come before the read, and the reload before the preview is built.
        InOrder lockThenRead = inOrder(groupRepository, messageRepository, entityManager);
        lockThenRead.verify(groupRepository).findByIdForUpdate(groupId);
        lockThenRead.verify(messageRepository).findTopByGroup_IdOrderByTimestampDescIdDesc(groupId);
        lockThenRead.verify(entityManager).refresh(deletedMessage);
        verify(groupRepository).updateLatestMessageIfNotStale(
                eq(groupId),
                eq("Message deleted"),
                eq("alice"),
                eq(deletedMessage.getTimestamp()),
                eq(300L));
    }

    /**
     * A deleted system message keeps "System" as the sender, in the stored preview and in the sidebar update.
     */
    @Test
    void refreshGroupLatestMessage_deletedSystemMessage_returnsSystemSender() {
        Message deletedMessage = buildMessage(300L, user, group, "joined", Instant.now());
        deletedMessage.setMessageType(MessageType.SYSTEM);
        deletedMessage.setDeletedAt(Instant.now());
        Long groupId = Objects.requireNonNull(group.getId());
        when(groupRepository.findByIdForUpdate(groupId)).thenReturn(Optional.of(group));
        when(messageRepository.findTopByGroup_IdOrderByTimestampDescIdDesc(groupId)).thenReturn(Optional.of(deletedMessage));
        when(groupRepository.updateLatestMessageIfNotStale(
                groupId, "Message deleted", "System", deletedMessage.getTimestamp(), 300L)).thenReturn(1);

        Optional<GroupSummaryUpdate> update = messageService.refreshGroupLatestMessage(groupId, 300L);

        assertThat(update).get().extracting(GroupSummaryUpdate::getLatestMessageSender).isEqualTo("System");
    }

    /**
     * Moderating an older message leaves the preview alone.
     */
    @Test
    void refreshGroupLatestMessage_skipsWhenModeratedMessageIsNotLatest() {
        Message latest = buildMessage(400L, user, group, "newest", Instant.now());
        Long groupId = Objects.requireNonNull(group.getId());

        when(groupRepository.findByIdForUpdate(groupId)).thenReturn(Optional.of(group));
        when(messageRepository.findTopByGroup_IdOrderByTimestampDescIdDesc(groupId)).thenReturn(Optional.of(latest));

        assertThat(messageService.refreshGroupLatestMessage(groupId, 300L)).isEmpty();

        verify(groupRepository, never()).updateLatestMessageIfNotStale(
                anyLong(), anyString(), anyString(), any(Instant.class), anyLong());
        verify(groupRepository, never()).clearLatestMessageIfEmpty(anyLong());
    }

    /**
     * A rejected conditional update is accepted quietly.
     */
    @Test
    void refreshGroupLatestMessage_skipsWhenConcurrentNewerSummaryExists() {
        Message latest = buildMessage(300L, user, group, "old", Instant.now());
        Long groupId = Objects.requireNonNull(group.getId());

        when(groupRepository.findByIdForUpdate(groupId)).thenReturn(Optional.of(group));
        when(messageRepository.findTopByGroup_IdOrderByTimestampDescIdDesc(groupId)).thenReturn(Optional.of(latest));
        when(groupRepository.updateLatestMessageIfNotStale(
                anyLong(), anyString(), anyString(), any(Instant.class), anyLong())).thenReturn(0);

        assertThat(messageService.refreshGroupLatestMessage(groupId, 300L)).isEmpty();

        verify(groupRepository).updateLatestMessageIfNotStale(
                eq(groupId),
                eq("old"),
                eq("alice"),
                eq(latest.getTimestamp()),
                eq(300L));
    }

    /**
     * A group with no messages has its preview cleared.
     */
    @Test
    void refreshGroupLatestMessage_clearsSummaryOnlyWhenGroupHasNoMessages() {
        Long groupId = Objects.requireNonNull(group.getId());

        when(groupRepository.findByIdForUpdate(groupId)).thenReturn(Optional.of(group));
        when(messageRepository.findTopByGroup_IdOrderByTimestampDescIdDesc(groupId)).thenReturn(Optional.empty());
        when(groupRepository.clearLatestMessageIfEmpty(groupId)).thenReturn(1);

        assertThat(messageService.refreshGroupLatestMessage(groupId, 300L)).isEmpty();

        verify(groupRepository).clearLatestMessageIfEmpty(groupId);
    }

    private Message buildMessage(Long id, User messageUser, Group messageGroup, String content, Instant timestamp) {
        Message message = new Message();
        message.setId(id);
        message.setUser(messageUser);
        message.setGroup(messageGroup);
        message.setContent(content);
        message.setTimestamp(timestamp);
        return message;
    }
}
