# Sidebar and unread counts

The left sidebar lists the user's groups, each with its latest message preview and an unread badge. It updates in realtime while the user is in another chat, and unread counts survive logout.

## What users see

- Groups sorted by latest activity, each with an initials avatar and the latest message, its sender and time. The user's own messages read "You: …".
- A search box that filters the loaded groups by name, in the browser.
- A per-group unread badge and a total unread count.
- Changes to their groups as they happen: new messages, members joining or leaving, renames, their own role changing, or being removed from a group.
- Buttons to create a group or join with a link.
- An account menu with the theme picker (six themes, remembered in the browser) and Log out.

## How it works

**Initial load.** `GET /api/groups` returns each group with its latest-message fields and `unreadCount`. The server computes all unread counts with one query (`findUnreadCountRowsByUserId`).

**Latest message.** The `groups` table stores the latest message's preview, sender and time. A new message updates them with a conditional `UPDATE` that only succeeds when the incoming message is newer, by timestamp and then by id. Concurrent senders therefore never overwrite a newer preview, without locking the row. Editing or deleting the latest message refreshes the preview after the moderation transaction commits (`refreshGroupLatestMessage`).

**Realtime updates.** Each user subscribes once to `/topic/user.{username}.group-updates` and receives `GroupSummaryUpdate` payloads from `GroupSummaryUpdatePublisher`. There are two delivery modes:

| Mode | Used for | Timing |
|------|----------|--------|
| Fan-out to members | New messages, an edit or delete of the latest message, membership system events, name or description changes | Buffered 3 s per group; updates in that window are merged field by field (a newer value wins, a missing one keeps the buffered value), so a message after a rename keeps the new name. The preview always comes from the later message |
| Direct to one user | Being kicked, banned or leaving (`removed=true`); own role changes | Immediate |

Fan-out skips members who have no open `group-updates` subscription anywhere in the cluster, using a per-user counter in Redis. The client ignores updates older than what it already shows, so updates arriving out of order are harmless.

**Unread counts.** Each membership row stores a read cursor, `group_participants.last_read_message_id`. Unread is the number of messages in the group newer than the cursor. When the user views a group, the client sends `POST /api/groups/{groupId}/read` with the latest visible message id and clears the badge locally. For groups the user is not viewing, the client increments the badge itself when a summary update arrives; `GroupSummaryUpdate` does not carry an unread count.

## API

| Endpoint | Purpose |
|----------|---------|
| `GET /api/groups` | Groups with latest message and `unreadCount` |
| `POST /api/groups/{groupId}/read` | Move the read cursor (`lastReadMessageId` must belong to the group) |
| STOMP `/topic/user.{username}.group-updates` | Realtime `GroupSummaryUpdate` payloads |

Every event that publishes a `GroupSummaryUpdate`, with example payloads: [38](../records/tasks/38_GROUP_SUMMARY_UPDATE.md).

## Known gaps

- Mark-read writes once per call, and a busy group can trigger many calls. Batching on the client and keeping the cursor from moving backwards are planned in [41](../records/tasks/41_READ_CURSOR_WRITE_SCALING.md) (draft).
- The fan-out still loops over all members and reads their usernames on each flush; only the publish is skipped for offline users.
- The browser test for a rename followed by a message (`SIDE-027`) is missing: it needs an ephemeral stack, and Playwright has no sidebar test yet. The merge itself is unit-tested (`SIDE-036`, [51](../records/bugs/51_SIDEBAR_RENAME_LOST_IN_BUFFER.md)).
- Buffers are per instance, so a stalled flush can send an older name after a newer rename from another instance ([51](../records/bugs/51_SIDEBAR_RENAME_LOST_IN_BUFFER.md), Known limit).

## Records

- [05 Group latest message update strategy](../records/tasks/05_GROUP_LATEST_MESSAGE_UPDATE_STRATEGY.md)
- [06 Realtime group sidebar update strategy](../records/tasks/06_REALTIME_GROUP_SIDEBAR_UPDATE_STRATEGY.md)
- [07 Unread messages and notifications](../records/tasks/07_UNREAD_MESSAGES_NOTIFICATION_STRATEGY.md)
- [11 Group summary update fan-out scaling](../records/tasks/11_GROUP_SUMMARY_UPDATE_FANOUT_SCALING.md): 3 s buffering and online-only fan-out
- [38 `GroupSummaryUpdate` payload](../records/tasks/38_GROUP_SUMMARY_UPDATE.md)
- [41 Read cursor write scaling](../records/tasks/41_READ_CURSOR_WRITE_SCALING.md)
- [51 A group rename is lost when a message follows it](../records/bugs/51_SIDEBAR_RENAME_LOST_IN_BUFFER.md)
- [55 Frontend UI redesign](../records/tasks/55_FRONTEND_UI_REDESIGN.md): search, avatars and account menu
