# Public History Returns the Oldest 100 Messages

> Status: done (DEBT-036 and DEBT-010 in [technical-debt.md](../../technical-debt.md))

## Current Problem

`MessageRepository.findAllPublicMessageIds` selected public messages with `ORDER BY m.timestamp ASC LIMIT 100`, so `GET /api/messages/public` always returned the first 100 messages ever sent. The endpoint had no cursor, and the chat page turned off paging for the public chat.

The public chat also had its own loader in `ChatPage`, without the check group loads have that the chat is still open when the response arrives.

## Examples (status quo, before the fix)

1. The public chat has 105 messages. Alice sends another one and sees it, because it arrives over the WebSocket.
2. Alice reloads. The chat shows messages 1 to 100. Her message is gone, and nothing she can do brings it up.

The second problem: Alice opens the public chat and quickly switches to a group. The public response arrives last and replaces the group's messages.

## Possible Solutions

### 1. Page public history like group history

- How it works: newest page first, then older pages by the `(timestamp, id)` cursor. The chat page uses one loader for both kinds of chat.
- Pros: every message can be reached; the late-response check covers the public chat too; less code in the page.
- Cons: the public chat first shows 10 messages instead of 100, and loads more on scroll.
- Recommended: Yes

### 2. Only return the latest 100

- How it works: sort descending, then reverse.
- Pros: a one-line query change.
- Cons: older messages still cannot be reached.
- Recommended: No

## Implementation details

### Phase 1 - Page public history - **Done**

- `GET /api/messages/public` accepts `beforeTimestamp`, `beforeId` and `size`, with the same rules as the group endpoint.
- `size` defaults to 100, not 10: the legacy `classic.html` sends no size and cannot page.
- `ChatPage` loads both kinds of chat through `loadChatMessages`. `ChatArea` fills tall screens in the public chat too ([28](./28_TALL_VIEWPORT_GROUP_HISTORY_LOADING.md)).

- `ChatPage` counts chat openings, and ignores a response from an earlier visit to the same chat. Without this, a late older page could leave a gap in the history. Reopening a chat also requests the newest page again instead of reusing a pending request.

## Examples (after the fix)

1. With 105 messages, Alice reloads and sees the newest 10, including her own. Scrolling up loads the rest, down to message 1.
2. Alice switches to a group before the public response arrives. Only the group's messages are shown.

Tests: MSG-013, MSG-033 to MSG-035 and MSG-038 in the [messaging matrix](../../testing/features/messaging/matrix.csv).

## Known limit

The index `idx_messages_group_timestamp_id` was made for group history. Whether PostgreSQL also uses it to sort public messages (`group_id IS NULL`) was not measured. If public history gets slow, check the query plan and consider a partial index on `(timestamp DESC, id DESC) WHERE group_id IS NULL`.
