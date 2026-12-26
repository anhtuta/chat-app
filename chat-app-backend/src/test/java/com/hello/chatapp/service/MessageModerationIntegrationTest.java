package com.hello.chatapp.service;

import com.hello.chatapp.dto.MessageResponse;
import com.hello.chatapp.dto.MessageResponseMapper;
import com.hello.chatapp.entity.Group;
import com.hello.chatapp.entity.Message;
import com.hello.chatapp.entity.User;
import com.hello.chatapp.repository.GroupRepository;
import com.hello.chatapp.repository.MessageRepository;
import com.hello.chatapp.repository.UserRepository;
import com.hello.chatapp.support.IsolatedH2DataSourceSupport;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import javax.sql.DataSource;
import java.sql.Connection;
import java.util.Objects;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Verifies the group preview refresh that follows a moderation, against a real database and connection pool.
 */
@DataJpaTest
@Import({MessageModerationService.class, MessageService.class})
@DirtiesContext
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class MessageModerationIntegrationTest {

    /**
     * Isolates the database and limits the pool, so that running out of connections shows up.
     */
    @DynamicPropertySource
    static void registerSmallConnectionPool(DynamicPropertyRegistry registry) {
        IsolatedH2DataSourceSupport.register(registry, MessageModerationIntegrationTest.class);
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> 2);
        registry.add("spring.datasource.hikari.connection-timeout", () -> 2000);
    }

    @Autowired
    private MessageModerationService messageModerationService;

    @Autowired
    private MessageService messageService;

    @Autowired
    private MessageRepository messageRepository;

    @Autowired
    private GroupRepository groupRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @MockitoBean
    private GroupAuthorizationService groupAuthorizationService;

    @MockitoBean
    private GroupMembershipService groupMembershipService;

    @MockitoBean
    private RealtimeMessageDeliveryService realtimeMessageDeliveryService;

    @MockitoBean
    private GroupSummaryUpdatePublisher groupSummaryUpdatePublisher;

    @MockitoBean
    private MessageResponseMapper messageResponseMapper;

    /**
     * Maps persisted messages without object-storage URLs.
     */
    @BeforeEach
    void setUp() {
        when(messageResponseMapper.toResponse(any(Message.class)))
                .thenAnswer(invocation -> MessageResponse.fromMessage(invocation.getArgument(0)));
    }

    /**
     * With only one connection free, the preview is still refreshed: the moderation does not need a second one.
     */
    @Test
    void editMessage_refreshesPreviewWithOneFreeConnection() throws Exception {
        User author = saveUser();
        Message message = saveLatestMessage(author, "before edit");

        try (Connection otherRequest = dataSource.getConnection()) {
            messageModerationService.editMessage(author, message.getId(), "after edit");
        }

        assertThat(preview(message)).isEqualTo("after edit");
        verify(groupSummaryUpdatePublisher).publishToGroupMembers(
                eq(message.getGroup().getId()),
                argThat(update -> "after edit".equals(update.getLatestMessage())
                        && author.getUsername().equals(update.getLatestMessageSender())));
    }

    /**
     * Open-in-view shares one persistence context across the request, so the refresh must not trust a copy of the
     * message that was loaded before another request changed it.
     */
    @Test
    void refreshGroupLatestMessage_ignoresStaleCopyInRequestPersistenceContext() {
        User author = saveUser();
        Message message = saveLatestMessage(author, "loaded earlier");
        EntityManager requestEntityManager = entityManagerFactory.createEntityManager();
        TransactionSynchronizationManager.bindResource(entityManagerFactory,
                new EntityManagerHolder(requestEntityManager));
        try {
            messageRepository.findById(message.getId()).orElseThrow();
            new JdbcTemplate(dataSource).update("UPDATE messages SET content = ? WHERE id = ?",
                    "changed by another request", message.getId());

            messageService.refreshGroupLatestMessage(message.getGroup().getId(), message.getId());
        } finally {
            TransactionSynchronizationManager.unbindResource(entityManagerFactory);
            requestEntityManager.close();
        }

        assertThat(preview(message)).isEqualTo("changed by another request");
    }

    /**
     * Saves a user with a unique name.
     */
    private User saveUser() {
        return userRepository.saveAndFlush(new User("user-" + UUID.randomUUID(), "secret", "Author"));
    }

    /**
     * Saves a new group whose latest message has the given content.
     */
    private Message saveLatestMessage(User author, String content) {
        Group group = groupRepository.saveAndFlush(new Group("Moderation", author));
        return messageService.saveGroupMessage(group, author, content);
    }

    /**
     * Reads the stored preview of the message's group.
     */
    private String preview(Message message) {
        Long groupId = Objects.requireNonNull(message.getGroup().getId());
        return groupRepository.findById(groupId).orElseThrow().getLatestMessage();
    }
}
