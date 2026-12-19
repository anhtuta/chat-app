package com.hello.seed;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.stream.IntStream;

/**
 * Setup-only seeder for the Gatling fanout fixture (record t-44, Phase 4): groups of fixed size whose members
 * belong to no other performance group, so a message's fanout is known.
 *
 * <p>Layout, from {@code u601} upwards (the low users are left to e2e and the bot simulator):
 * <ul>
 *   <li>{@code Perf small 1..5}: 10 members each, {@code u601..u650};</li>
 *   <li>{@code Perf medium 1..3}: 50 members each, {@code u651..u800};</li>
 *   <li>{@code Perf large 1}: 200 members, {@code u801..u1000}.</li>
 * </ul>
 * The first member of each group is its creator and LEADER. The Gatling fanout simulation finds each user's group
 * by its {@code Perf } name prefix and connects {@code u601} upwards. Run after {@link UserSeeder}; existing groups are
 * skipped by name, and the run fails if one of them does not have its full member count.
 */
public class PerformanceGroupSeeder {

    private static final int FIRST_USER = 601;
    private static final String NAME_PREFIX = "Perf ";

    private static final GroupClass[] CLASSES = {
            new GroupClass("small", 5, 10),
            new GroupClass("medium", 3, 50),
            new GroupClass("large", 1, 200)
    };

    public static void main(String[] args) {
        try (Connection connection =
                DriverManager.getConnection(SeedConstants.DB_URL, SeedConstants.DB_USER, SeedConstants.DB_PASSWORD)) {
            seedGroups(connection);
        } catch (SQLException e) {
            System.err.println("Error seeding performance groups: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }
    }

    private static void seedGroups(Connection connection) throws SQLException {
        // Each group is committed together with its participants, so a failure leaves no partial group behind.
        connection.setAutoCommit(false);
        Timestamp now = Timestamp.from(Instant.now());
        int nextUser = FIRST_USER;
        for (GroupClass groupClass : CLASSES) {
            for (int i = 1; i <= groupClass.groupCount(); i++) {
                String groupName = NAME_PREFIX + groupClass.name() + " " + i;
                int firstMember = nextUser;
                nextUser += groupClass.membersPerGroup();
                int existingMembers = existingMemberCount(connection, groupName);
                if (existingMembers >= 0) {
                    if (existingMembers != groupClass.membersPerGroup()) {
                        throw new SQLException("Group '" + groupName + "' has " + existingMembers + " members instead of " +
                                groupClass.membersPerGroup() + ". Delete it and run this seeder again.");
                    }
                    System.out.println("Group '" + groupName + "' already exists, skipping...");
                    continue;
                }
                long groupId;
                try {
                    groupId = insertGroup(connection, groupName, userId(connection, firstMember), now);
                    insertParticipants(connection, groupId, firstMember, groupClass.membersPerGroup(), now);
                    connection.commit();
                } catch (SQLException e) {
                    connection.rollback();
                    throw e;
                }
                System.out.println("Created group: " + groupName + " (id=" + groupId + ") with u" + firstMember +
                        "..u" + (nextUser - 1));
            }
        }
        if (nextUser - 1 > SeedConstants.USER_COUNT) {
            throw new SQLException("Layout needs users up to u" + (nextUser - 1) + " but UserSeeder creates " +
                    SeedConstants.USER_COUNT);
        }
    }

    /** Returns how many members the group named {@code groupName} has, or {@code -1} if there is no such group. */
    private static int existingMemberCount(Connection connection, String groupName) throws SQLException {
        String sql = "SELECT COUNT(gp.user_id) FROM groups g LEFT JOIN group_participants gp ON gp.group_id = g.id " +
                "WHERE g.name = ? GROUP BY g.id";
        try (PreparedStatement stmt = connection.prepareStatement(sql)) {
            stmt.setString(1, groupName);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next() ? rs.getInt(1) : -1;
            }
        }
    }

    private static long userId(Connection connection, int userNumber) throws SQLException {
        try (PreparedStatement stmt = connection.prepareStatement("SELECT id FROM users WHERE username = ?")) {
            stmt.setString(1, "u" + userNumber);
            try (ResultSet rs = stmt.executeQuery()) {
                if (!rs.next()) {
                    throw new SQLException("User u" + userNumber + " does not exist. Please run UserSeeder first.");
                }
                return rs.getLong(1);
            }
        }
    }

    private static long insertGroup(Connection connection, String groupName, long createdBy, Timestamp now)
            throws SQLException {
        // max_members is omitted so the groups stay unlimited (NULL), like GroupSeeder's.
        String sql = "INSERT INTO groups (name, created_by, created_at) VALUES (?, ?, ?) RETURNING id";
        try (PreparedStatement stmt = connection.prepareStatement(sql)) {
            stmt.setString(1, groupName);
            stmt.setLong(2, createdBy);
            stmt.setTimestamp(3, now);
            try (ResultSet rs = stmt.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    private static void insertParticipants(Connection connection, long groupId, int firstMember, int memberCount,
            Timestamp now) throws SQLException {
        String sql = "INSERT INTO group_participants (group_id, user_id, joined_at, role) " +
                "SELECT ?, id, ?, CASE WHEN username = ? THEN 'LEADER' ELSE 'MEMBER' END FROM users WHERE username = ?";
        try (PreparedStatement stmt = connection.prepareStatement(sql)) {
            for (int user = firstMember; user < firstMember + memberCount; user++) {
                stmt.setLong(1, groupId);
                stmt.setTimestamp(2, now);
                stmt.setString(3, "u" + firstMember);
                stmt.setString(4, "u" + user);
                stmt.addBatch();
            }
            // The SELECT inserts nothing for a user that does not exist.
            int inserted = IntStream.of(stmt.executeBatch()).sum();
            if (inserted != memberCount) {
                throw new SQLException("Only " + inserted + " of the users u" + firstMember + "..u" +
                        (firstMember + memberCount - 1) + " exist. Please run UserSeeder first.");
            }
        }
    }

    /** One size class of the fixture: how many groups and how many members each. */
    private record GroupClass(String name, int groupCount, int membersPerGroup) {
    }
}
