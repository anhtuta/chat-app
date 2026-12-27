# Messaging

Users send text messages to the public chat or to a group, scroll back through history, and edit or delete messages. Photos and videos are covered in [media messages](./media-messages.md).

## What users can do

- Send a text message to the public chat or a group they belong to.
- Load older messages by scrolling up.
- Edit their own text messages.
- Delete their own messages. Group leaders and co-leaders can also edit and delete other members' messages (see [group roles and permissions](./group-roles-and-permissions.md)).

The chat groups consecutive messages from one sender under a single avatar and name, and separates days with a divider. Edit and Delete appear on a message when it is hovered or focused. Edited messages are labelled, and deleted ones leave a "Message deleted" placeholder. The header shows the member count and connection state, with a banner while the connection is down. Text cannot be sent until it is back, and stays in the message box. Attachments still can, because they are uploaded over HTTP.

## How it works

**Sending.** The client sends a STOMP frame to `/app/chat.send` (public) or `/app/group.send` (with `groupId`). `WebSocketController` checks group membership, saves the message through `MessageService`, and publishes the `MessageResponse` to `/topic/public` or `/topic/group.{id}` on every instance (see [realtime delivery](./realtime-delivery.md)). A group message also updates the group's latest message and members' sidebars (see [sidebar and unread](./sidebar-and-unread.md)).

**History.** Public and group history are paged by a cursor of `(timestamp, id)`. The client asks for the newest page first, then pages older with the last message's `beforeTimestamp` and `beforeId`. On tall screens, where the first page does not fill the view, the client fetches older pages until it can scroll, up to a small cap, then shows a "Load older messages" button.

**Edit and delete.** `PATCH` and `DELETE /api/messages/{id}` go through `MessageModerationService` and return the updated `MessageResponse` to the caller. After the commit the same payload is published to the chat's topic, and clients replace the message with the same `id`. A client that has not loaded the message does not add it. An edit saves the old text in `message_edit_history`. Delete is a soft delete (`deleted_at`, `deleted_by`). If the message was the group's latest, the group's stored preview is refreshed after the transaction commits, and members' sidebars are updated.

**Message types.** `TEXT`, `IMAGE`, `VIDEO`, `AUDIO`, `FILE` and `SYSTEM`. System messages record group events such as joins, kicks and role changes.

## API

| Endpoint | Purpose |
|----------|---------|
| STOMP `/app/chat.send`, `/app/group.send` | Send a text message |
| `GET /api/messages/public?beforeTimestamp=&beforeId=&size=` | Public chat history page |
| `GET /api/messages/groups/{groupId}?beforeTimestamp=&beforeId=&size=` | Group history page |
| `PATCH /api/messages/{messageId}` | Edit text |
| `DELETE /api/messages/{messageId}` | Soft delete |

The full `MessageResponse` payload and every place it is published: [39](../records/tasks/39_MESSAGE_RESPONSE.md).

## Rules

- Page size defaults to 10 for groups and 100 for the public chat, and is clamped to 1–100. `beforeTimestamp` and `beforeId` must be sent together.
- Only text messages can be edited. Deleted messages cannot be edited, and an edit must change the text.
- In the public chat, only the author can edit or delete.
- In a group, the author must still be a member to edit or delete their own message.

## Concurrency and consistency

- Messages have an optimistic-lock `version`. Two edits or deletes on the same message cannot both win: the loser gets HTTP 409.
- The same message can arrive from history and from the WebSocket. Each `MessageResponse` carries a `freshnessKey` built from the message and attachment timestamps, and the client keeps the copy with the newer key.

## Known gaps

- The server does not confirm a sent message. If the connection has died but the browser has not noticed yet, the message is lost ([60](../records/bugs/60_UNSENT_TEXT_IS_LOST.md)).
- A client that is disconnected during an edit or delete misses it until it reloads the chat.
- The legacy `static/classic.html` page still shows text starting with `[SYSTEM] ` as a system message. The main UI decides by `messageType` ([49](../records/bugs/49_SPOOFED_SYSTEM_MESSAGES.md)).

## Records

- [19 Message moderation optimistic locking](../records/bugs/19_MESSAGE_MODERATION_OPTIMISTIC_LOCKING.md)
- [28 Tall viewport group history loading](../records/bugs/28_TALL_VIEWPORT_GROUP_HISTORY_LOADING.md)
- [39 `MessageResponse` payload](../records/tasks/39_MESSAGE_RESPONSE.md)
- [42 Message freshness key](../records/bugs/42_MESSAGE_FRESHNESS_KEY.md)
- [45 Database writes after commit](../records/bugs/45_AFTER_COMMIT_DATABASE_WRITES.md)
- [49 Users can fake system messages](../records/bugs/49_SPOOFED_SYSTEM_MESSAGES.md)
- [56 Public history returns the oldest messages](../records/bugs/56_PUBLIC_HISTORY_OLDEST_MESSAGES.md)
- [59 Changing the theme resets the open chat](../records/bugs/59_THEME_CHANGE_REMOUNTS_CHAT.md)
- [60 Text sent while disconnected is lost](../records/bugs/60_UNSENT_TEXT_IS_LOST.md)
- [55 Frontend UI redesign](../records/tasks/55_FRONTEND_UI_REDESIGN.md): message grouping, inline actions and reconnect banner
