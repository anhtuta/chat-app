package com.hello.chatapp.service;

import com.hello.chatapp.constant.GroupRole;
import com.hello.chatapp.constant.MediaScanStatus;
import com.hello.chatapp.constant.MediaStatus;
import com.hello.chatapp.constant.MessageType;
import com.hello.chatapp.dto.GroupResponse;
import com.hello.chatapp.dto.MessageResponse;
import com.hello.chatapp.dto.MessageResponseMapper;
import com.hello.chatapp.entity.Group;
import com.hello.chatapp.entity.Message;
import com.hello.chatapp.entity.MessageEditHistory;
import com.hello.chatapp.entity.MessageMedia;
import com.hello.chatapp.entity.User;
import com.hello.chatapp.exception.ForbiddenException;
import com.hello.chatapp.repository.GroupRepository;
import com.hello.chatapp.repository.MessageEditHistoryRepository;
import com.hello.chatapp.repository.MessageRepository;
import com.hello.chatapp.repository.UserRepository;
import com.hello.chatapp.storage.ObjectStorageProviderType;
import com.hello.chatapp.support.IsolatedH2DataSourceSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Who may edit and delete another member's group message, through the services on H2.
 * Covers the matrix rows GRP-027 to GRP-029.
 */
@DataJpaTest
@Import({
        GroupService.class,
        GroupMembershipService.class,
        GroupAuthorizationService.class,
        MessageService.class,
        SystemMessageService.class,
        MessageModerationService.class,
        GroupMessageModerationPermissionIntegrationTest.RealtimeStubConfig.class
})
@DirtiesContext
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class GroupMessageModerationPermissionIntegrationTest {

    private static final String NO_PERMISSION = "You do not have permission";

    @Autowired
    private GroupService groupService;

    @Autowired
    private GroupMembershipService groupMembershipService;

    @Autowired
    private MessageService messageService;

    @Autowired
    private MessageModerationService messageModerationService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private GroupRepository groupRepository;

    @Autowired
    private MessageRepository messageRepository;

    @Autowired
    private MessageEditHistoryRepository messageEditHistoryRepository;

    private User leader;
    private User coLeader;
    private User elder;
    private User member;
    private User author;
    private Group group;

    /**
     * Gives the context its own database.
     */
    @DynamicPropertySource
    static void registerIsolatedDataSource(DynamicPropertyRegistry registry) {
        IsolatedH2DataSourceSupport.register(registry, GroupMessageModerationPermissionIntegrationTest.class);
    }

    /**
     * Creates a new group with a leader, a co-leader, an elder, a member and user C, the author of the messages.
     */
    @BeforeEach
    void createGroupWithEveryRole() {
        leader = persistUser("leader");
        coLeader = persistUser("co-leader");
        elder = persistUser("elder");
        member = persistUser("member");
        author = persistUser("author");
        GroupResponse created = groupService.createGroup(
                "moderation-" + UUID.randomUUID(),
                null,
                leader,
                List.of(coLeader.getId(), elder.getId(), member.getId(), author.getId()),
                null);
        groupMembershipService.updateMemberRole(leader, created.getId(), coLeader.getId(), GroupRole.CO_LEADER);
        groupMembershipService.updateMemberRole(leader, created.getId(), elder.getId(), GroupRole.ELDER);
        group = groupRepository.findById(created.getId()).orElseThrow();
    }

    // GRP-027 Leader and co-leader can edit another member's text message
    // Preconditions: user A is the leader; user B is a co-leader; user C has sent two text messages.
    // Expected: 1. Both messages show the new text 2. Each records its editor and keeps the old text in history.

    /** GRP-027 step 1: the leader edits C's text message. */
    @Test
    void grp027_leaderEditsAnotherMembersTextMessage() {
        Message message = messageService.saveGroupMessage(group, author, "first");

        // Step 1. A edits one message
        messageModerationService.editMessage(leader, message.getId(), "edited by leader");

        // Expected: the message shows the new text, records A as editor and keeps the old text
        assertEdited(message, "edited by leader", leader, "first");
    }

    /** GRP-027 step 2: the co-leader edits C's other text message. */
    @Test
    void grp027_coLeaderEditsAnotherMembersTextMessage() {
        Message message = messageService.saveGroupMessage(group, author, "second");

        // Step 2. B edits the other
        messageModerationService.editMessage(coLeader, message.getId(), "edited by co-leader");

        // Expected: the message shows the new text, records B as editor and keeps the old text
        assertEdited(message, "edited by co-leader", coLeader, "second");
    }

    // GRP-028 Leader and co-leader can delete another member's message
    // Preconditions: user A is the leader; user B is a co-leader; user C has sent a text and a media message.
    // Expected: both messages are marked deleted and record who deleted them.

    /** GRP-028 step 1: the leader deletes C's text message. */
    @Test
    void grp028_leaderDeletesAnotherMembersTextMessage() {
        Message message = messageService.saveGroupMessage(group, author, "text");

        // Step 1. A deletes one message
        messageModerationService.deleteMessage(leader, message.getId());

        // Expected: the message is marked deleted by A
        assertDeletedBy(message, leader);
    }

    /** GRP-028 step 2: the co-leader deletes C's media message. */
    @Test
    void grp028_coLeaderDeletesAnotherMembersMediaMessage() {
        Message message = messageService.saveGroupMediaMessage(
                group, author, MessageType.IMAGE, List.of(imageAttachment()));

        // Step 2. B deletes the other
        messageModerationService.deleteMessage(coLeader, message.getId());

        // Expected: the message is marked deleted by B
        assertDeletedBy(message, coLeader);
    }

    // GRP-029 Elder and member cannot edit or delete another member's message
    // Preconditions: user A is an elder; user B is a member; user C has sent a message.
    // Expected: 1. Every attempt is refused as forbidden 2. The message is unchanged.

    /** GRP-029 step 1: an elder cannot edit C's message. */
    @Test
    void grp029_elderCannotEditAnotherMembersMessage() {
        assertEditRefused(elder);
    }

    /** GRP-029 step 1: a member cannot edit C's message. */
    @Test
    void grp029_memberCannotEditAnotherMembersMessage() {
        assertEditRefused(member);
    }

    /** GRP-029 step 2: an elder cannot delete C's message. */
    @Test
    void grp029_elderCannotDeleteAnotherMembersMessage() {
        assertDeleteRefused(elder);
    }

    /** GRP-029 step 2: a member cannot delete C's message. */
    @Test
    void grp029_memberCannotDeleteAnotherMembersMessage() {
        assertDeleteRefused(member);
    }

    /** C sends a message, the actor tries to edit it, and the refusal leaves it unchanged. */
    private void assertEditRefused(User actor) {
        Message message = messageService.saveGroupMessage(group, author, "original");

        // Step 1. The actor tries to edit it
        assertThatThrownBy(() -> messageModerationService.editMessage(actor, message.getId(), "edited"))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageStartingWith(NO_PERMISSION);

        // Expected: the message is unchanged
        assertUnchanged(message);
    }

    /** C sends a message, the actor tries to delete it, and the refusal leaves it unchanged. */
    private void assertDeleteRefused(User actor) {
        Message message = messageService.saveGroupMessage(group, author, "original");

        // Step 2. The actor tries to delete it
        assertThatThrownBy(() -> messageModerationService.deleteMessage(actor, message.getId()))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageStartingWith(NO_PERMISSION);

        // Expected: the message is unchanged
        assertUnchanged(message);
    }

    /** The stored message has the new content, the editor, and one history row with the old content. */
    private void assertEdited(Message message, String newContent, User editor, String oldContent) {
        Message stored = messageRepository.findById(message.getId()).orElseThrow();
        assertThat(stored.getContent()).isEqualTo(newContent);
        assertThat(stored.getUpdatedBy().getId()).isEqualTo(editor.getId());
        assertThat(stored.getUpdatedAt()).isNotNull();
        assertThat(historyOf(message))
                .singleElement()
                .satisfies(history -> {
                    assertThat(history.getOldContent()).isEqualTo(oldContent);
                    assertThat(history.getUpdatedBy().getId()).isEqualTo(editor.getId());
                });
    }

    /** The stored message is soft-deleted by the given user. */
    private void assertDeletedBy(Message message, User deleter) {
        Message stored = messageRepository.findById(message.getId()).orElseThrow();
        assertThat(stored.getDeletedAt()).isNotNull();
        assertThat(stored.getDeletedBy().getId()).isEqualTo(deleter.getId());
    }

    /** The stored message keeps its content and was neither edited nor deleted. */
    private void assertUnchanged(Message message) {
        Message stored = messageRepository.findById(message.getId()).orElseThrow();
        assertThat(stored.getContent()).isEqualTo("original");
        assertThat(stored.getUpdatedAt()).isNull();
        assertThat(stored.getDeletedAt()).isNull();
        assertThat(historyOf(message)).isEmpty();
    }

    /** Edit history rows of the message. */
    private List<MessageEditHistory> historyOf(Message message) {
        return messageEditHistoryRepository.findAll().stream()
                .filter(history -> history.getMessage().getId().equals(message.getId()))
                .toList();
    }

    /** A ready image attachment; nothing is uploaded, only the row is stored. */
    private MessageMedia imageAttachment() {
        MessageMedia attachment = new MessageMedia();
        attachment.setAttachmentOrder(0);
        attachment.setStorageProvider(ObjectStorageProviderType.S3);
        attachment.setBucket("chat-media");
        attachment.setObjectKey("media/test/" + UUID.randomUUID() + ".png");
        attachment.setOriginalFilename("photo.png");
        attachment.setDeclaredMimeType("image/png");
        attachment.setSizeBytes(1024L);
        attachment.setStatus(MediaStatus.MEDIA_READY);
        attachment.setScanStatus(MediaScanStatus.SCAN_PASSED);
        return attachment;
    }

    /** Persists a unique user for this integration suite. */
    private User persistUser(String suffix) {
        return userRepository.saveAndFlush(new User(
                "moderate-" + suffix + "-" + UUID.randomUUID(),
                "secret",
                "Moderate " + suffix));
    }

    /**
     * Stubs realtime publishers and message mapping so these tests do not require STOMP or storage.
     */
    @TestConfiguration
    static class RealtimeStubConfig {

        /** No-op membership publisher for role changes. */
        @Bean
        GroupMembershipRealtimePublisher groupMembershipRealtimePublisher() {
            return mock(GroupMembershipRealtimePublisher.class);
        }

        /** No-op profile publisher for group-service wiring. */
        @Bean
        GroupProfileRealtimePublisher groupProfileRealtimePublisher() {
            return mock(GroupProfileRealtimePublisher.class);
        }

        /** No-op chat delivery for moderated messages. */
        @Bean
        RealtimeMessageDeliveryService realtimeMessageDeliveryService() {
            return mock(RealtimeMessageDeliveryService.class);
        }

        /** No-op sidebar publisher for moderated messages. */
        @Bean
        GroupSummaryUpdatePublisher groupSummaryUpdatePublisher() {
            return mock(GroupSummaryUpdatePublisher.class);
        }

        /** Maps persisted messages without object-storage URLs. */
        @Bean
        MessageResponseMapper messageResponseMapper() {
            MessageResponseMapper mapper = mock(MessageResponseMapper.class);
            when(mapper.toResponse(any(Message.class)))
                    .thenAnswer(invocation -> MessageResponse.fromMessage(invocation.getArgument(0)));
            return mapper;
        }
    }
}
