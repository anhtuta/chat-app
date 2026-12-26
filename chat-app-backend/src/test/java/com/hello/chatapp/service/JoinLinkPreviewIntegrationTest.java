package com.hello.chatapp.service;

import com.hello.chatapp.constant.JoinLinkStatus;
import com.hello.chatapp.dto.GroupJoinLinkResponse;
import com.hello.chatapp.dto.GroupResponse;
import com.hello.chatapp.dto.JoinLinkPreviewResponse;
import com.hello.chatapp.entity.GroupJoinLink;
import com.hello.chatapp.entity.User;
import com.hello.chatapp.exception.BadRequestException;
import com.hello.chatapp.exception.NotFoundException;
import com.hello.chatapp.repository.GroupJoinLinkRepository;
import com.hello.chatapp.repository.UserRepository;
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

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

/**
 * GCH-046: a join link's preview for each state of the link and its group.
 */
@DataJpaTest
@Import({
        GroupService.class,
        GroupMembershipService.class,
        GroupAuthorizationService.class,
        MessageService.class,
        SystemMessageService.class,
        JoinLinkPreviewIntegrationTest.RealtimeStubConfig.class
})
@DirtiesContext
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class JoinLinkPreviewIntegrationTest {

    @DynamicPropertySource
    static void registerIsolatedDataSource(DynamicPropertyRegistry registry) {
        IsolatedH2DataSourceSupport.register(registry, JoinLinkPreviewIntegrationTest.class);
    }

    @Autowired
    private GroupService groupService;

    @Autowired
    private GroupMembershipService groupMembershipService;

    @Autowired
    private GroupJoinLinkRepository groupJoinLinkRepository;

    @Autowired
    private UserRepository userRepository;

    private User leader;
    private GroupResponse group;

    /** Precondition: a group with a limit of 2 and only its leader. */
    @BeforeEach
    void createGroup() {
        leader = persistUser("Minh Pham");
        group = groupService.createGroup("Backend Guild", "Behind the API", leader, List.of(), 2);
    }

    /** Expected: an active link shows the group, who invites and when the link expires. */
    @Test
    void gch046_activeLink_describesGroupAndInviter() {
        Instant expiresAt = Instant.now().plus(Duration.ofDays(7));
        String token = createLink(expiresAt).getToken();

        JoinLinkPreviewResponse preview = groupMembershipService.previewJoinLink(token);

        assertThat(preview).isEqualTo(JoinLinkPreviewResponse.builder()
                .status(JoinLinkStatus.ACTIVE)
                .groupName("Backend Guild")
                .description("Behind the API")
                .memberCount(1L)
                .maxMembers(2)
                .createdByFullname("Minh Pham")
                .expiresAt(expiresAt)
                .build());
    }

    /** Expected: once the group is at its limit, the same link says it is full and still describes the group. */
    @Test
    void gch046_groupAtLimit_isFull() {
        String token = createLink(null).getToken();
        groupMembershipService.joinByToken(persistUser("Linh Tran"), token);

        JoinLinkPreviewResponse preview = groupMembershipService.previewJoinLink(token);

        assertThat(preview.getStatus()).isEqualTo(JoinLinkStatus.FULL);
        assertThat(preview.getMemberCount()).isEqualTo(2);
        assertThat(preview.getGroupName()).isEqualTo("Backend Guild");
    }

    /** Expected: an expired link says so and reveals nothing about the group. */
    @Test
    void gch046_expiredLink_hasOnlyStatus() {
        GroupJoinLinkResponse created = createLink(Instant.now().plus(Duration.ofDays(1)));
        GroupJoinLink link = groupJoinLinkRepository.findById(created.getId()).orElseThrow();
        link.setExpiresAt(Instant.now().minusSeconds(1));
        groupJoinLinkRepository.saveAndFlush(link);

        assertThat(groupMembershipService.previewJoinLink(created.getToken()))
                .isEqualTo(JoinLinkPreviewResponse.builder().status(JoinLinkStatus.EXPIRED).build());
    }

    /** Expected: a revoked link says so and reveals nothing about the group. */
    @Test
    void gch046_revokedLink_hasOnlyStatus() {
        GroupJoinLinkResponse created = createLink(null);
        groupMembershipService.revokeJoinLink(leader, group.getId(), created.getId());

        assertThat(groupMembershipService.previewJoinLink(created.getToken()))
                .isEqualTo(JoinLinkPreviewResponse.builder().status(JoinLinkStatus.REVOKED).build());
    }

    /** Expected: a made-up token is not found. */
    @Test
    void gch046_unknownToken_isNotFound() {
        assertThatThrownBy(() -> groupMembershipService.previewJoinLink("made-up"))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Join link not found");
    }

    /** An archived group can't be joined, so its links show no preview either. */
    @Test
    void archivedGroup_isRefused() {
        String token = createLink(null).getToken();
        groupMembershipService.leaveGroup(leader, group.getId());

        assertThatThrownBy(() -> groupMembershipService.previewJoinLink(token))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Group is archived");
    }

    /** Creates a join link as the leader. */
    private GroupJoinLinkResponse createLink(Instant expiresAt) {
        return groupMembershipService.createJoinLink(leader, group.getId(), expiresAt);
    }

    /** Persists a user with a unique username. */
    private User persistUser(String fullname) {
        return userRepository.saveAndFlush(new User("preview-" + UUID.randomUUID(), "secret", fullname));
    }

    /**
     * Replaces the realtime publishers, which need a broker.
     */
    @TestConfiguration
    static class RealtimeStubConfig {

        /** No-op membership publisher. */
        @Bean
        GroupMembershipRealtimePublisher groupMembershipRealtimePublisher() {
            return mock(GroupMembershipRealtimePublisher.class);
        }

        /** No-op profile publisher. */
        @Bean
        GroupProfileRealtimePublisher groupProfileRealtimePublisher() {
            return mock(GroupProfileRealtimePublisher.class);
        }
    }
}
