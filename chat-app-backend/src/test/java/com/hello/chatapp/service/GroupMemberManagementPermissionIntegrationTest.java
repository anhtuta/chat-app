package com.hello.chatapp.service;

import com.hello.chatapp.constant.GroupRole;
import com.hello.chatapp.dto.GroupResponse;
import com.hello.chatapp.entity.GroupBan;
import com.hello.chatapp.entity.GroupParticipant;
import com.hello.chatapp.entity.User;
import com.hello.chatapp.exception.BadRequestException;
import com.hello.chatapp.exception.ForbiddenException;
import com.hello.chatapp.exception.NotFoundException;
import com.hello.chatapp.repository.GroupBanRepository;
import com.hello.chatapp.repository.GroupParticipantRepository;
import com.hello.chatapp.repository.GroupRepository;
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

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

/**
 * Who may kick, ban, unban, change roles and transfer leadership, through the services on H2.
 * Covers the matrix rows GRP-005, 006, 010, 016 to 020, 024 and 025.
 */
@DataJpaTest
@Import({
        GroupService.class,
        GroupMembershipService.class,
        GroupAuthorizationService.class,
        MessageService.class,
        SystemMessageService.class,
        GroupMemberManagementPermissionIntegrationTest.RealtimeStubConfig.class
})
@DirtiesContext
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class GroupMemberManagementPermissionIntegrationTest {

    @Autowired
    private GroupService groupService;

    @Autowired
    private GroupMembershipService groupMembershipService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private GroupRepository groupRepository;

    @Autowired
    private GroupParticipantRepository groupParticipantRepository;

    @Autowired
    private GroupBanRepository groupBanRepository;

    private User leader;
    private User coLeader;
    private User elder;
    private User member;
    private User otherMember;
    private User banned;
    private User outsider;
    private Long groupId;

    /**
     * Gives the context its own database.
     */
    @DynamicPropertySource
    static void registerIsolatedDataSource(DynamicPropertyRegistry registry) {
        IsolatedH2DataSourceSupport.register(registry, GroupMemberManagementPermissionIntegrationTest.class);
    }

    /**
     * Creates a new group with every role: a leader, a co-leader, an elder and two members, plus a
     * banned user and a user who is not in the group.
     */
    @BeforeEach
    void createGroupWithEveryRole() {
        leader = persistUser("leader");
        coLeader = persistUser("co-leader");
        elder = persistUser("elder");
        member = persistUser("member");
        otherMember = persistUser("other-member");
        banned = persistUser("banned");
        outsider = persistUser("outsider");
        GroupResponse group = groupService.createGroup(
                uniqueName("roles"),
                null,
                leader,
                List.of(coLeader.getId(), elder.getId(), member.getId(), otherMember.getId(), banned.getId()),
                null);
        groupId = group.getId();
        groupMembershipService.updateMemberRole(leader, groupId, coLeader.getId(), GroupRole.CO_LEADER);
        groupMembershipService.updateMemberRole(leader, groupId, elder.getId(), GroupRole.ELDER);
        groupMembershipService.banMember(leader, groupId, banned.getId(), "spam");
    }

    // GRP-005 Plain member is refused every member-management action
    // Preconditions: user A (member) is a member; user B (otherMember) is a member; user C (banned) is banned.
    // Expected: 1. Every action is refused as forbidden 2. Roles, members, bans are unchanged.

    /** GRP-005 step 1: a plain member cannot kick. */
    @Test
    void grp005_memberCannotKick() {
        GroupState before = snapshot();

        // Step 1. A tries to kick B
        assertThatThrownBy(() -> groupMembershipService.kickMember(member, groupId, otherMember.getId()))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageStartingWith("You do not have permission");

        // Expected: roles, members and bans are unchanged
        assertThat(snapshot()).isEqualTo(before);
    }

    /** GRP-005 step 2: a plain member cannot ban. */
    @Test
    void grp005_memberCannotBan() {
        GroupState before = snapshot();

        // Step 2. A tries to ban B
        assertThatThrownBy(() -> groupMembershipService.banMember(member, groupId, otherMember.getId(), "spam"))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageStartingWith("You do not have permission");

        // Expected: roles, members and bans are unchanged
        assertThat(snapshot()).isEqualTo(before);
    }

    /** GRP-005 step 3: a plain member cannot unban. */
    @Test
    void grp005_memberCannotUnban() {
        GroupState before = snapshot();

        // Step 3. A tries to unban C
        assertThatThrownBy(() -> groupMembershipService.unbanMember(member, groupId, banned.getId()))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageStartingWith("You do not have permission");

        // Expected: roles, members and bans are unchanged
        assertThat(snapshot()).isEqualTo(before);
    }

    /** GRP-005 step 4: a plain member cannot list bans. */
    @Test
    void grp005_memberCannotListBans() {
        // Step 4. A tries to list bans
        assertThatThrownBy(() -> groupMembershipService.listBans(member, groupId))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageStartingWith("You do not have permission");
    }

    /** GRP-005 step 5: a plain member cannot change a role. */
    @Test
    void grp005_memberCannotChangeRole() {
        GroupState before = snapshot();

        // Step 5. A tries to change B's role
        assertThatThrownBy(() -> groupMembershipService.updateMemberRole(
                member, groupId, otherMember.getId(), GroupRole.ELDER))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageStartingWith("You do not have permission");

        // Expected: roles, members and bans are unchanged
        assertThat(snapshot()).isEqualTo(before);
    }

    // GRP-006 Nobody can manage themselves
    // Preconditions: user A is the leader.
    // Step 1. A tries to kick, ban, change the role of A
    // Expected: each action is refused as forbidden.
    // GroupAuthorizationServiceTest#requireCanManageTarget_rejectsSelfManagement covers the unit level.

    /** GRP-006: the leader cannot kick themselves. */
    @Test
    void grp006_leaderCannotKickSelf() {
        assertThatThrownBy(() -> groupMembershipService.kickMember(leader, groupId, leader.getId()))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("You cannot perform this action on yourself");

        assertThat(roleOf(leader)).isEqualTo(GroupRole.LEADER);
    }

    /** GRP-006: the leader cannot ban themselves; banMember has its own self-check. */
    @Test
    void grp006_leaderCannotBanSelf() {
        assertThatThrownBy(() -> groupMembershipService.banMember(leader, groupId, leader.getId(), "self"))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("You cannot perform this action on yourself");

        assertThat(roleOf(leader)).isEqualTo(GroupRole.LEADER);
        assertThat(groupBanRepository.existsByGroup_IdAndUser_Id(groupId, leader.getId())).isFalse();
    }

    /** GRP-006: the leader cannot change their own role. */
    @Test
    void grp006_leaderCannotChangeOwnRole() {
        assertThatThrownBy(() -> groupMembershipService.updateMemberRole(
                leader, groupId, leader.getId(), GroupRole.CO_LEADER))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("You cannot perform this action on yourself");

        assertThat(roleOf(leader)).isEqualTo(GroupRole.LEADER);
    }

    // GRP-010 Kicking applies the target rules
    // Preconditions: user A is an elder; user B is a co-leader; user C is the leader.
    // Expected: 1. Both are refused as forbidden 2. B and C are still members.

    /** GRP-010 step 1: an elder cannot kick a co-leader. */
    @Test
    void grp010_elderCannotKickCoLeader() {
        // Step 1. A tries to kick B
        assertThatThrownBy(() -> groupMembershipService.kickMember(elder, groupId, coLeader.getId()))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("You cannot manage a member with a higher role than yours");

        // Expected: B is still a member
        assertThat(roleOf(coLeader)).isEqualTo(GroupRole.CO_LEADER);
    }

    /** GRP-010 step 2: a co-leader cannot kick the leader. */
    @Test
    void grp010_coLeaderCannotKickLeader() {
        // Step 2. B tries to kick C
        assertThatThrownBy(() -> groupMembershipService.kickMember(coLeader, groupId, leader.getId()))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("The leader cannot be managed by this action");

        // Expected: C is still a member
        assertThat(roleOf(leader)).isEqualTo(GroupRole.LEADER);
    }

    // GRP-016 Ban reason is limited to 500 characters
    // Preconditions: user A is the leader; users B and C are members.

    /** GRP-016 step 1: a 500-character reason is accepted. */
    @Test
    void grp016_banWith500CharacterReasonSucceeds() {
        // Step 1. A bans B with a 500-character reason
        groupMembershipService.banMember(leader, groupId, member.getId(), "r".repeat(500));

        // Expected: B is banned
        assertThat(groupBanRepository.existsByGroup_IdAndUser_Id(groupId, member.getId())).isTrue();
        assertThat(isMember(member)).isFalse();
    }

    /** GRP-016 step 2: a 501-character reason is refused. */
    @Test
    void grp016_banWith501CharacterReasonIsRefused() {
        // Step 2. A bans C with a 501-character reason
        assertThatThrownBy(() -> groupMembershipService.banMember(
                leader, groupId, otherMember.getId(), "r".repeat(501)))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Ban reason must be at most 500 characters");

        // Expected: the ban is refused and C is still a member
        assertThat(groupBanRepository.existsByGroup_IdAndUser_Id(groupId, otherMember.getId())).isFalse();
        assertThat(isMember(otherMember)).isTrue();
    }

    // GRP-017 Repeated ban and unban are refused
    // Preconditions: user A is the leader; user B (banned) is banned; user C (outsider) is not.

    /** GRP-017 step 1: banning a banned user again is refused. */
    @Test
    void grp017_banningBannedUserAgainIsRefused() {
        // Step 1. A bans B again
        assertThatThrownBy(() -> groupMembershipService.banMember(leader, groupId, banned.getId(), "again"))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("User is already banned from this group");

        assertThat(groupBanRepository.findByGroupIdWithUsers(groupId))
                .extracting(ban -> ban.getUser().getId())
                .containsExactly(banned.getId());
    }

    /** GRP-017 step 2: unbanning a user who is not banned is refused. */
    @Test
    void grp017_unbanningUserWhoIsNotBannedIsRefused() {
        // Step 2. A unbans C
        assertThatThrownBy(() -> groupMembershipService.unbanMember(leader, groupId, outsider.getId()))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Ban not found");
    }

    // GRP-018 Demoted moderator loses permissions at once
    // Preconditions: user A is the leader; user B is a co-leader; user C is a member.

    /** GRP-018 step 1: the leader demotes the co-leader to member. */
    @Test
    void grp018_leaderDemotesCoLeaderToMember() {
        // Step 1. A changes B's role to member
        groupMembershipService.updateMemberRole(leader, groupId, coLeader.getId(), GroupRole.MEMBER);

        // Expected: B's role is member
        assertThat(roleOf(coLeader)).isEqualTo(GroupRole.MEMBER);
    }

    /** GRP-018 step 2: the demoted co-leader can no longer kick. */
    @Test
    void grp018_demotedCoLeaderCannotKick() {
        groupMembershipService.updateMemberRole(leader, groupId, coLeader.getId(), GroupRole.MEMBER);

        // Step 2. B tries to kick C
        assertThatThrownBy(() -> groupMembershipService.kickMember(coLeader, groupId, member.getId()))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("You do not have permission to kick_members");

        // Expected: the kick is refused and C is still a member
        assertThat(isMember(member)).isTrue();
    }

    // GRP-019 LEADER cannot be assigned through a role change
    // Preconditions: user A is the leader; user B is a member.

    /** GRP-019: a role change to LEADER is refused. */
    @Test
    void grp019_roleChangeToLeaderIsRefused() {
        // Step 1. A tries to change B's role to leader
        assertThatThrownBy(() -> groupMembershipService.updateMemberRole(
                leader, groupId, member.getId(), GroupRole.LEADER))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Use leadership transfer to assign LEADER");

        // Expected: 1. The change is refused 2. A is still the only leader
        assertThat(leaders()).containsExactly(leader.getId());
        assertThat(roleOf(member)).isEqualTo(GroupRole.MEMBER);
    }

    // GRP-020 Co-leader can promote a member up to co-leader
    // Preconditions: user A is a co-leader; user B is a member.

    /** GRP-020: a co-leader promotes a member to co-leader. */
    @Test
    void grp020_coLeaderPromotesMemberToCoLeader() {
        // Step 1. A changes B's role to co-leader
        groupMembershipService.updateMemberRole(coLeader, groupId, member.getId(), GroupRole.CO_LEADER);

        // Expected: B's role is co-leader
        assertThat(roleOf(member)).isEqualTo(GroupRole.CO_LEADER);
    }

    // GRP-024 Only the leader can transfer leadership
    // Preconditions: user A is a co-leader; user B is the leader.
    // Expected: 1. Both are refused as forbidden 2. B is still the leader.

    /** GRP-024 step 1: a co-leader cannot transfer leadership to themselves. */
    @Test
    void grp024_coLeaderCannotTransferLeadershipToSelf() {
        // Step 1. A tries to transfer leadership to themselves
        assertThatThrownBy(() -> groupMembershipService.transferLeadership(coLeader, groupId, coLeader.getId()))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("Only the leader can transfer leadership");

        // Expected: B is still the leader
        assertThat(leaders()).containsExactly(leader.getId());
    }

    /** GRP-024 step 2: a co-leader cannot transfer leadership to another member. */
    @Test
    void grp024_coLeaderCannotTransferLeadershipToAnotherMember() {
        // Step 2. A tries to transfer it to another member
        assertThatThrownBy(() -> groupMembershipService.transferLeadership(coLeader, groupId, member.getId()))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("Only the leader can transfer leadership");

        // Expected: B is still the leader
        assertThat(leaders()).containsExactly(leader.getId());
        assertThat(roleOf(member)).isEqualTo(GroupRole.MEMBER);
    }

    // GRP-025 Leadership can only go to another member
    // Preconditions: user A is the leader; user B (outsider) is not in the group.
    // Expected: 1. Both are refused 2. A is still the leader.

    /** GRP-025 step 1: the leader cannot transfer leadership to themselves. */
    @Test
    void grp025_leaderCannotTransferLeadershipToSelf() {
        // Step 1. A transfers leadership to A
        assertThatThrownBy(() -> groupMembershipService.transferLeadership(leader, groupId, leader.getId()))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("newLeaderUserId must be another member");

        // Expected: A is still the leader
        assertThat(leaders()).containsExactly(leader.getId());
    }

    /** GRP-025 step 2: the leader cannot transfer leadership to a user outside the group. */
    @Test
    void grp025_leaderCannotTransferLeadershipToNonMember() {
        // Step 2. A transfers leadership to B
        assertThatThrownBy(() -> groupMembershipService.transferLeadership(leader, groupId, outsider.getId()))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("You are not a member of this group");

        // Expected: A is still the leader, and B did not join
        assertThat(leaders()).containsExactly(leader.getId());
        assertThat(isMember(outsider)).isFalse();
    }

    /** Roles of the current members and the banned user ids, to prove an action changed nothing. */
    private GroupState snapshot() {
        Map<Long, GroupRole> roles = groupParticipantRepository
                .findByGroup(groupRepository.findById(groupId).orElseThrow())
                .stream()
                .collect(Collectors.toMap(participant -> participant.getUser().getId(), GroupParticipant::getRole));
        Set<Long> bans = groupBanRepository.findByGroupIdWithUsers(groupId).stream()
                .map(GroupBan::getUser)
                .map(User::getId)
                .collect(Collectors.toSet());
        return new GroupState(roles, bans);
    }

    /** The role of a current member. */
    private GroupRole roleOf(User user) {
        return groupParticipantRepository.findByGroupIdAndUserId(groupId, user.getId())
                .orElseThrow()
                .getRole();
    }

    /** Whether the user is a current member. */
    private boolean isMember(User user) {
        return groupParticipantRepository.findByGroupIdAndUserId(groupId, user.getId()).isPresent();
    }

    /** User ids of the members whose role is LEADER. */
    private List<Long> leaders() {
        return snapshot().roles().entrySet().stream()
                .filter(entry -> entry.getValue() == GroupRole.LEADER)
                .map(Map.Entry::getKey)
                .toList();
    }

    /** Persists a unique user for this integration suite. */
    private User persistUser(String suffix) {
        return userRepository.saveAndFlush(new User(
                "perm-" + suffix + "-" + UUID.randomUUID(),
                "secret",
                "Perm " + suffix));
    }

    /** Unique group names avoid collisions across dirty or concurrent runs. */
    private String uniqueName(String suffix) {
        return "perm-" + suffix + "-" + UUID.randomUUID();
    }

    /** Member roles by user id, and banned user ids, of the group. */
    private record GroupState(Map<Long, GroupRole> roles, Set<Long> bans) {
    }

    /**
     * Stubs realtime publishers so these tests do not require STOMP.
     */
    @TestConfiguration
    static class RealtimeStubConfig {

        /** No-op membership publisher for kick, ban, unban and role events. */
        @Bean
        GroupMembershipRealtimePublisher groupMembershipRealtimePublisher() {
            return mock(GroupMembershipRealtimePublisher.class);
        }

        /** No-op profile publisher for group-service wiring. */
        @Bean
        GroupProfileRealtimePublisher groupProfileRealtimePublisher() {
            return mock(GroupProfileRealtimePublisher.class);
        }
    }
}
