# Group roles and permissions test plan

> Status: approved (2026-12-20)

Feature: [group-roles-and-permissions](../../../features/group-roles-and-permissions.md) · Matrix: [matrix.csv](./matrix.csv)

## Scope

All 24 rows that are not `done`: 9 `P0`, 12 `P1` and 3 `P2`. `P0` rows come
first; `P2` rows are included only where they fit a test class that is being
written anyway.

## Decisions

- **`GRP-039` (`P0`): the server ends a user's group subscription when their
  kick, ban or leave commits.** Decided 2026-12-20. It replaces relying on the client to
  unsubscribe ([record
  15](../../../records/tasks/15_GROUP_ROLES_AND_PERMISSIONS.md), Task 12.5),
  which let a modified client keep reading a private group. No check is added per
  message. The code change must:
  - run after commit, and cover every open connection of the user;
  - reach every instance, because the user may be connected to another one. The
    `removed=true` update is not enough: an instance receives it only if the
    client subscribed to its personal updates;
  - find connections by user, which the subscription tracking in
    `CustomRabbitMQBrokerHandler` does not support yet (it is keyed by session);
  - handle a subscribe that passed its membership check just before the
    kick, ban or leave committed.

  The row for leaving belongs in the `group-chat` matrix, which is not written
  yet. Its test goes in the same file and PR as `GRP-039`.

## Shared setup

- **Backend, group with every role** (phases 1 and 2): a leader, a co-leader, an
  elder and two members, created through the services, plus a banned user and
  one outside the group: the `@BeforeEach` of
  `GroupMemberManagementPermissionIntegrationTest`. Exists.
- **Raw STOMP client** (phase 3): `RawStompClient` in `e2e/helpers/stomp.ts`
  speaks STOMP over the raw WebSocket endpoint on a logged-in session and never
  unsubscribes by itself, unlike the web app. Exists.
- **E2E, group with every role** (phases 3 and 4): `createGroupWithRoles` in
  `e2e/helpers/groups.ts` registers a leader, a co-leader, an elder, a member and
  an outsider, creates a new group through the REST API and sets the roles,
  because in the seeded groups everyone except the leader is a member. Each test
  creates its own group, so tests can run in parallel. Its API clients start with
  no cookies: inside the runner `request.newContext()` would inherit the seed
  user's session. Exists.
- **Postgres for JUnit** (phase 5): the H2 tests cannot prove row-lock behavior.
  `PostgresContainerSupport` starts one disposable Postgres per test JVM with
  Docker commands and gives each test class its own database, migrated by
  Flyway and validated against the entities (`PostgresSchemaIntegrationTest`).
  A test class registers it in `@DynamicPropertySource` and carries
  `@Tag("docker")` and `@EnabledIf("…DockerAvailability#isAvailable")`, so it
  runs weekly. Race tests commit from several threads, so they create their own
  rows instead of relying on rollback. Exists.

## Phases

| # | Rows | Level | Test file | Notes |
|---|---|---|---|---|
| 1 | `GRP-005`, `006`, `010`, `016` to `020`, `024`, `025` | api | `GroupMemberManagementPermissionIntegrationTest` (new) | Who may kick, ban, change roles and transfer. Includes the two `P2` ban rows |
| 1 | `GRP-022`, `046` | unit, api | Extend `GroupMembershipServiceTest` and `GroupArchiveHistoryIntegrationTest` | Add the missing demotion, kick, ban and unban cases |
| 2 | `GRP-027` to `029` | api | `GroupMessageModerationPermissionIntegrationTest` (new) | Who may edit and delete others' messages |
| 3 | `GRP-039` | external integration | `e2e/tests/group-revocation.spec.ts` (new) | Own PR, with the code change; also tests leaving. `@mutate @multi_instance`; also check the test fails without the change |
| 4 | `GRP-034` to `038` | browser E2E | `e2e/tests/group-roles.spec.ts` (new) | `@mutate`, so ephemeral stack only. Most tests are `test.fixme` until bug records 53 and 54 are fixed |
| 5 | `GRP-048`, `049` | external integration | `GroupMembershipLockingIntegrationTest` (new) | Needs the Postgres setup |
| Later | `GRP-044` | browser E2E | Extend `multi-instance.spec.ts` | `P2`; the existing test already proves delivery across instances |

Phases 1 to 3 close all 9 `P0` gaps. Phases 1 and 2 run on every pull request,
the others weekly.

## Not automated

None.
