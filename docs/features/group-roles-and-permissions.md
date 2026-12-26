# Group roles and permissions

Each group member has one of four roles. The role decides what the member may do in that group: adding and removing members, managing roles, editing group details and moderating messages.

## Roles and permissions

Roles from highest to lowest: `LEADER`, `CO_LEADER`, `ELDER`, `MEMBER`. Each group has exactly one leader.

| Permission | Leader | Co-leader | Elder | Member |
|------------|:------:|:---------:|:-----:|:------:|
| `READ_MESSAGES`, `SEND_MESSAGES` | ✓ | ✓ | ✓ | ✓ |
| `CREATE_JOIN_LINK`, `ADD_MEMBERS`, `KICK_MEMBERS` | ✓ | ✓ | ✓ | |
| `BAN_MEMBERS`, `UNBAN_MEMBERS` | ✓ | ✓ | | |
| `MANAGE_ROLES`, `MANAGE_GROUP_DETAILS` | ✓ | ✓ | | |
| `EDIT_ANY_TEXT_MESSAGE`, `DELETE_ANY_MESSAGE` | ✓ | ✓ | | |
| `TRANSFER_LEADERSHIP` | ✓ | | | |

The matrix lives in `GroupAuthorizationService.permissionsForRole`. `GET /api/groups/{groupId}` returns the caller's role and permissions, and the UI uses them to show or hide actions.

## What members can do

- Kick, ban and unban members.
- Promote or demote a member to `CO_LEADER`, `ELDER` or `MEMBER`.
- Transfer leadership; the old leader becomes a `MEMBER`.
- Edit any text message or delete any message in the group (moderation). Everyone can edit or delete their own messages; see [messaging](./messaging.md).

In the UI these actions are in the Group details side panel. The Members tab has a menu on each row with only the actions the user may take on that member. A new role applies at once; kick, ban and transfer ask for confirmation. The Banned tab lists bans, and Overview explains the user's own role in plain words.

## API

| Endpoint | Purpose |
|----------|---------|
| `DELETE /api/groups/{groupId}/members/{userId}` | Kick |
| `GET`, `POST /api/groups/{groupId}/bans` | List bans, ban a member (optional reason) |
| `DELETE /api/groups/{groupId}/bans/{userId}` | Unban |
| `PATCH /api/groups/{groupId}/members/{userId}/role` | Change role |
| `POST /api/groups/{groupId}/leadership-transfer` | Transfer leadership |

## Rules

When acting on another member (kick, ban, role change), `requireCanManageTarget` checks that:

- the actor is not acting on themselves,
- the actor's role has the permission,
- the target is not the leader, and
- the target's role is not higher than the actor's. The same role is allowed, so a co-leader can kick another co-leader.

Other rules:

- `LEADER` cannot be assigned through a role change; use leadership transfer. A co-leader may promote a member up to `CO_LEADER`, their own rank.
- A banned user is removed from the group and cannot rejoin or be added until unbanned. Ban reason: at most 500 characters.
- Kicked or banned users can no longer edit or delete their old messages in the group.
- Every role change or removal writes a system message. The affected user gets an immediate sidebar update with their new role, or `removed=true`.
- A kicked, banned or leaving user stops receiving the group's messages at once: the server ends their group subscriptions on every instance after the change commits, whatever their client does (see [realtime delivery](./realtime-delivery.md)).

## Concurrency

- Kick, ban, demote and leave lock the `groups` row before checking permissions, so a demoted moderator cannot finish an action they just lost the right to.
- Moderating a message locks the actor's own membership row (`lockActorParticipantForModeration`) before checking permissions, so it serializes with kick, ban and demote of that actor without blocking other edits in the group.

## Known gaps

- Moderated edits and deletes are not pushed to other clients in realtime (record 15, Task 12.4, planned).
- Realtime guards for archived groups are not built yet (Task 12.6, planned). Some Phase 13 tests are also still planned.
- The chat page never loads the caller's permissions, so leaders and co-leaders see no edit or delete on others' messages (record 53, not fixed).
- The Group details panel can lose the permissions it fetched when the sidebar entry changes, hiding the row menus and the Invite links and Banned tabs (record 54, not fixed).

## Records

- [15 Group roles and permissions](../records/tasks/15_GROUP_ROLES_AND_PERMISSIONS.md): full design and permission table
- [23 Message moderation vs membership auth race](../records/bugs/23_MESSAGE_MODERATION_MEMBERSHIP_AUTH_RACE.md)
- [24 Membership mutation: lock before auth](../records/bugs/24_MEMBERSHIP_MUTATION_AUTH_LOCK_ORDER.md)
- [53 Moderators see no edit or delete on others' messages](../records/bugs/53_MODERATORS_SEE_NO_MESSAGE_ACTIONS.md)
- [54 Group Details loses its permissions when the sidebar changes](../records/bugs/54_GROUP_DETAILS_PERMISSIONS_WIPED_BY_SIDEBAR.md)
- [55 Frontend UI redesign](../records/tasks/55_FRONTEND_UI_REDESIGN.md): the side panel and row menu
