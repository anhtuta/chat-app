# Group chat

Besides the public chat that every user sees, users can create groups and chat with their members. Members join when added by someone with permission or by opening a join link. A group can cap its number of members.

## What users can do

- Create a group with a name, an optional description, invited members and an optional member limit.
- See their groups in the sidebar and open one to chat (see [messaging](./messaging.md)).
- Update the group's name, description or member limit (needs `MANAGE_GROUP_DETAILS`).
- Add members, or create a join link that others can open to join.
- Leave a group.

Who may do what depends on the member's role; see [group roles and permissions](./group-roles-and-permissions.md).

## API

| Endpoint | Purpose |
|----------|---------|
| `POST /api/groups` | Create a group |
| `GET /api/groups` | The user's groups, with latest message and unread count |
| `GET /api/groups/{groupId}` | Group details, including the caller's role and permissions |
| `PATCH /api/groups/{groupId}` | Update name, description or `maxMembers` |
| `GET /api/groups/users` | All users, for the create-group picker |
| `GET /api/groups/{groupId}/members` | Members, paged and searchable |
| `GET /api/groups/{groupId}/addable-users` | Users who could be added |
| `POST /api/groups/{groupId}/members` | Add members |
| `DELETE /api/groups/{groupId}/members/me` | Leave the group |
| `GET`, `POST /api/groups/{groupId}/join-links` | List or create join links |
| `DELETE /api/groups/{groupId}/join-links/{joinLinkId}` | Revoke a join link |
| `POST /api/groups/join-links/{token}/join` | Join with a link |

Kick, ban, role change and leadership transfer endpoints are listed in [group roles and permissions](./group-roles-and-permissions.md).

## Rules and limits

- The creator becomes the group's `LEADER`; everyone else starts as `MEMBER`.
- Name: at most 200 characters. Description: at most 1000.
- `maxMembers`: omitted, `null` or `0` means unlimited; negative values are rejected. When the group is full, adding or joining fails with an error the UI shows. Changing the limit does not remove existing members.
- At most 500 users per add request.
- Join links can have an expiry time, which must be in the future, and can be revoked. Banned users cannot join.
- The leader must transfer leadership before leaving, unless they are the last member.
- When the last member leaves, the group is archived. Archived groups reject changes and new messages.
- Every membership change writes a system message into the group (`USER_JOINED`, `USER_LEFT`, and so on) and updates members' sidebars.

## Concurrency

Membership changes lock the `groups` row first (`lockActiveGroup`), then check permissions. Locking before the check means a concurrent kick or demotion cannot slip between the check and the write, and a join cannot land in a group that the last member is leaving.

## Records

- [21 Last-member leave vs concurrent join](../records/bugs/21_LAST_MEMBER_LEAVE_CONCURRENT_JOIN.md)
- [24 Membership mutation: lock before auth](../records/bugs/24_MEMBERSHIP_MUTATION_AUTH_LOCK_ORDER.md)
- [26 Group member limit](../records/tasks/26_GROUP_MEMBER_LIMIT.md)
- [15 Group roles and permissions](../records/tasks/15_GROUP_ROLES_AND_PERMISSIONS.md): join links and member management were built there
