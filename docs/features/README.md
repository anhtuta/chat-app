# Features

How each feature of the app works today. Unlike [records](../records/README.md), these files are kept up to date: when a change alters a feature, update its file here and add or update the record that explains why.

Suggested reading order for newcomers is top to bottom.

| Feature | Covers |
|---------|--------|
| [Authentication](./authentication.md) | Register, login, logout, Spring Session in Redis, WebSocket handshake |
| [Realtime delivery](./realtime-delivery.md) | One WebSocket per tab, multi-instance fan-out through RabbitMQ |
| [Messaging](./messaging.md) | Sending, history paging, editing and deleting messages |
| [Group chat](./group-chat.md) | Creating, joining and leaving groups, join links, member limit |
| [Group roles and permissions](./group-roles-and-permissions.md) | Leader / co-leader / elder / member, kick, ban, moderation |
| [Sidebar and unread counts](./sidebar-and-unread.md) | Latest message preview, realtime sidebar, unread badges |
| [Media messages](./media-messages.md) | Photo and video upload, video processing, object storage |

## Planned

These have a design record but are not built yet:

- Search: [27](../records/tasks/27_SEARCH_FEATURE.md)
- Online users in a group: [40](../records/tasks/40_GROUP_ONLINE_USERS_SIDEBAR.md)

## Writing a feature doc

Describe the current behavior, not the history. Use these sections, skipping any that don't apply:

1. Intro: what the feature is, in two or three sentences
2. What users can do (or see)
3. How it works: main flow and key classes
4. API: REST endpoints and STOMP destinations
5. Rules and limits
6. Concurrency: guarantees that matter when changing the code
7. Known gaps: what's missing, linking draft records
8. Records: links to the records that shaped the feature
