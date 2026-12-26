package com.hello.chatapp.service;

import com.hello.chatapp.constant.GroupRole;
import com.hello.chatapp.dto.GroupResponse;
import com.hello.chatapp.dto.MessageResponse;
import com.hello.chatapp.dto.MessageResponseMapper;
import com.hello.chatapp.entity.Message;
import com.hello.chatapp.entity.User;
import com.hello.chatapp.exception.ForbiddenException;
import com.hello.chatapp.repository.GroupParticipantRepository;
import com.hello.chatapp.repository.GroupRepository;
import com.hello.chatapp.repository.UserRepository;
import com.hello.chatapp.support.PostgresContainerSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Races between membership changes and the actions they revoke, on a real Postgres, where row locks behave as in
 * production. Each test holds one transaction open, waits until the other one is blocked on a lock, then lets the
 * first one commit. Covers the matrix rows GRP-048 and GRP-049. Skipped without Docker.
 *
 * <p>The transactions commit from several threads, so the class does not run in a rolled-back test transaction and
 * each test creates its own group.
 */
@DataJpaTest
@Import({
        GroupService.class,
        GroupMembershipService.class,
        GroupAuthorizationService.class,
        MessageService.class,
        SystemMessageService.class,
        MessageModerationService.class,
        GroupMembershipLockingIntegrationTest.RealtimeStubConfig.class
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Tag("docker")
@EnabledIf("com.hello.chatapp.support.DockerAvailability#isAvailable")
class GroupMembershipLockingIntegrationTest {

    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(10);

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
    private GroupParticipantRepository groupParticipantRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private final CountDownLatch releaseFirst = new CountDownLatch(1);
    /** Counted down once the first transaction is inside {@link #awaitRelease()}, past the step under test. */
    private final CountDownLatch firstParked = new CountDownLatch(1);

    private User leader;
    private User coLeader;
    private User member;
    private Long groupId;

    /**
     * Gives this class its own Postgres database.
     */
    @DynamicPropertySource
    static void registerPostgres(DynamicPropertyRegistry registry) {
        PostgresContainerSupport.register(registry, GroupMembershipLockingIntegrationTest.class);
    }

    /**
     * Creates a new group with a leader, a co-leader and a member, committed.
     */
    @BeforeEach
    void createGroup() {
        leader = persistUser("leader");
        coLeader = persistUser("co-leader");
        member = persistUser("member");
        GroupResponse group = groupService.createGroup(
                "locking-" + UUID.randomUUID(),
                null,
                leader,
                List.of(coLeader.getId(), member.getId()),
                null);
        groupId = group.getId();
        groupMembershipService.updateMemberRole(leader, groupId, coLeader.getId(), GroupRole.CO_LEADER);
    }

    /**
     * Unblocks a transaction left waiting by a failed test and stops the threads.
     */
    @AfterEach
    void stopThreads() throws InterruptedException {
        releaseFirst.countDown();
        executor.shutdown();
        assertThat(executor.awaitTermination(LOCK_WAIT_TIMEOUT.toSeconds(), TimeUnit.SECONDS)).isTrue();
    }

    // GRP-048 A demoted moderator cannot finish a concurrent kick
    // Preconditions: user A (leader) is the leader; user B (coLeader) is a co-leader; user C (member) is a member.
    // Expected: 1. B's kick is refused 2. C is still a member.

    /** GRP-048: B's kick waits for A's demotion and is then refused, because it checks B's role after the lock. */
    @Test
    void grp048_kickByModeratorDemotedMeanwhileIsRefused() throws Exception {
        // Step 1. A demotes B and B kicks C at the same time
        Future<?> demotion = executor.submit(() -> transactionTemplate.executeWithoutResult(status -> {
            groupMembershipService.updateMemberRole(leader, groupId, coLeader.getId(), GroupRole.MEMBER);
            awaitRelease();
        }));
        awaitFirstTransactionParked(demotion);
        // B is still a co-leader for everyone outside the demotion's transaction
        assertThat(roleOf(coLeader)).isEqualTo(GroupRole.CO_LEADER);
        Future<?> kick = executor.submit(() -> groupMembershipService.kickMember(coLeader, groupId, member.getId()));
        awaitBlockedOnLock();

        // Step 2. Let the demotion commit first
        releaseFirst.countDown();
        demotion.get(LOCK_WAIT_TIMEOUT.toSeconds(), TimeUnit.SECONDS);

        // Expected: 1. B's kick is refused
        assertThatThrownBy(() -> kick.get(LOCK_WAIT_TIMEOUT.toSeconds(), TimeUnit.SECONDS))
                .hasCauseInstanceOf(ForbiddenException.class)
                .cause()
                .hasMessageStartingWith("You do not have permission");
        // Expected: 2. C is still a member
        assertThat(isMember(member)).isTrue();
        assertThat(roleOf(coLeader)).isEqualTo(GroupRole.MEMBER);
    }

    // GRP-049 Kicking waits for the target's message edit to finish
    // Preconditions: user A (leader) is the leader; user B (member) is a member editing their own message.
    // Expected: 1. The first edit is saved and the kick then succeeds 2. The second edit is refused.

    /** GRP-049 steps 1 and 2: the kick waits for B's edit, which passed its check, and succeeds once it commits. */
    @Test
    void grp049_kickWaitsForTargetsEditThenSucceeds() throws Exception {
        Message message = messageService.saveGroupMessage(
                groupRepository.findById(groupId).orElseThrow(), member, "before");

        // Step 1. B's edit passes its permission check
        Future<?> edit = executor.submit(() -> transactionTemplate.executeWithoutResult(status -> {
            messageModerationService.editMessage(member, message.getId(), "after");
            awaitRelease();
        }));
        awaitFirstTransactionParked(edit);

        // Step 2. A kicks B before the edit commits
        Future<?> kick = executor.submit(() -> groupMembershipService.kickMember(leader, groupId, member.getId()));
        awaitBlockedOnLock();
        assertThat(kick.isDone()).isFalse();
        releaseFirst.countDown();

        // Expected: 1. The first edit is saved and the kick then succeeds
        edit.get(LOCK_WAIT_TIMEOUT.toSeconds(), TimeUnit.SECONDS);
        kick.get(LOCK_WAIT_TIMEOUT.toSeconds(), TimeUnit.SECONDS);
        assertThat(contentOf(message)).isEqualTo("after");
        assertThat(isMember(member)).isFalse();
    }

    /** GRP-049 step 3: once the kick has committed, B's next edit is refused. */
    @Test
    void grp049_editAfterKickIsRefused() {
        Message message = messageService.saveGroupMessage(
                groupRepository.findById(groupId).orElseThrow(), member, "before");
        groupMembershipService.kickMember(leader, groupId, member.getId());

        // Step 3. B edits again
        assertThatThrownBy(() -> messageModerationService.editMessage(member, message.getId(), "again"))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("You are not a member of this group");

        // Expected: 2. The second edit is refused
        assertThat(contentOf(message)).isEqualTo("before");
    }

    /** Holds the first transaction open until the test releases it. */
    private void awaitRelease() {
        firstParked.countDown();
        try {
            if (!releaseFirst.await(LOCK_WAIT_TIMEOUT.toSeconds(), TimeUnit.SECONDS)) {
                throw new IllegalStateException("The test did not release the first transaction");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /**
     * Waits until a session of this database is waiting for a lock, which proves the second transaction reached the
     * row the first one holds.
     */
    private void awaitBlockedOnLock() throws InterruptedException {
        Instant deadline = Instant.now().plus(LOCK_WAIT_TIMEOUT);
        while (Instant.now().isBefore(deadline)) {
            Integer waiting = jdbcTemplate.queryForObject("""
                    SELECT count(*) FROM pg_stat_activity
                    WHERE datname = current_database() AND wait_event_type = 'Lock'
                    """, Integer.class);
            if (waiting != null && waiting > 0) {
                return;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("No transaction started waiting for a lock");
    }

    /**
     * Waits until the first transaction is parked in {@link #awaitRelease()}, still holding its locks. An
     * {@code idle in transaction} session would not prove that: a transaction is idle between any two statements.
     */
    private void awaitFirstTransactionParked(Future<?> first) throws InterruptedException {
        Instant deadline = Instant.now().plus(LOCK_WAIT_TIMEOUT);
        while (Instant.now().isBefore(deadline)) {
            assertThat(first.isDone()).as("the first transaction ended before it was released").isFalse();
            if (firstParked.await(20, TimeUnit.MILLISECONDS)) {
                return;
            }
        }
        throw new AssertionError("The first transaction did not reach its wait");
    }

    /** The committed role of a current member. */
    private GroupRole roleOf(User user) {
        return groupParticipantRepository.findByGroupIdAndUserId(groupId, user.getId())
                .orElseThrow()
                .getRole();
    }

    /** Whether the user is a current member, as committed. */
    private boolean isMember(User user) {
        return groupParticipantRepository.findByGroupIdAndUserId(groupId, user.getId()).isPresent();
    }

    /** The committed content of the message. */
    private String contentOf(Message message) {
        return jdbcTemplate.queryForObject("SELECT content FROM messages WHERE id = ?", String.class, message.getId());
    }

    /** Persists a unique user for this integration suite. */
    private User persistUser(String suffix) {
        return userRepository.saveAndFlush(new User(
                "lock-" + suffix + "-" + UUID.randomUUID(),
                "secret",
                "Lock " + suffix));
    }

    /**
     * Stubs realtime publishers and message mapping so these tests do not require STOMP or storage.
     */
    @TestConfiguration
    static class RealtimeStubConfig {

        /** No-op membership publisher for kick and role events. */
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
