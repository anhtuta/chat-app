# Users Can Fake System Messages

> Status: done

## Current Problem

A message that starts with `[SYSTEM] ` is shown as a system notice, whoever wrote it. A user can fake one in two ways:

1. **Sending.** `WebSocketController.isSystemMessage` checks the text sent by the client. If it has the prefix, the message is published but not saved. Besides looking official, it disappears on reload and can't be moderated.
2. **Editing.** `MessageModerationService.editMessage` has no prefix check, so a normal message can be edited to start with `[SYSTEM] `. This one is saved, and is shown as a system notice to everyone who loads the history.

Both work because `ChatMessageItem.tsx` decides by looking at the text. The prefix is left over from before `MessageType.SYSTEM` existed. Today only the connect and disconnect notices in the public chat still use it, and they are created by the server:

- `WebSocketSecurityChannelInterceptor.handleConnect`
- `WebSocketEventListener.handleWebSocketDisconnectListener`

Membership and group changes use `MessageType.SYSTEM` with a `SystemEventType`, which a client can't set.

This is also listed as `DEBT-002` in the technical debt audit.

## Examples (status quo, before the fix)

Eve sends this to `/app/group.send` in a group she belongs to:

```json
{ "content": "[SYSTEM] bob was banned", "groupId": 1 }
```

Every member sees the centered system line "bob was banned", without Eve's name. Nothing is stored.

Confirmed with a throwaway test of the controller: both the group and the public message were published, and `MessageService` was never called. The edit route and the display were found by reading the code.

## Possible Solutions

### 1. Decide by message type, never by text (chosen)

- How it works:
  - Backend: remove `isSystemMessage` and both branches in `WebSocketController`. Everything a client sends is saved as a normal message.
  - Backend: give the connect and disconnect notices `MessageType.SYSTEM`. They stay unsaved.
  - Frontend: in `ChatMessageItem.tsx`, treat the `[SYSTEM] ` prefix as a system notice only if `messageType` is `SYSTEM`.
- Pros: Closes sending and editing together. Users can still type the text `[SYSTEM] `, and it shows as a normal message with their name.
- Cons: Backend and frontend must change together. With only the backend fix, the text is saved but still looks like a system notice.
- Recommended: **Yes**.

### 2. Refuse or strip the prefix in user text

- How it works: return an error, or remove the prefix, on send and edit.
- Pros: Backend only.
- Cons: Every place that accepts text must remember the check, and the display still trusts text.
- Recommended: **No**.

### 3. Add `SystemEventType` values for connect and disconnect

- How it works: solution 1, plus `USER_CONNECTED` and `USER_DISCONNECTED`, so the prefix disappears completely.
- Pros: One format for all system messages.
- Cons: More changes in the backend enum, the frontend texts and the connected/disconnected styling.
- Recommended: **Later**, as a cleanup. It isn't needed to close the bug.

## Implementation details

Phase 1 - Stop trusting the prefix

- Implement solution 1. No migration is needed: prefixed messages were never saved by the send path.
- Tests: `MSG-031` in the [messaging matrix](../../testing/features/messaging/matrix.csv). `RTD-018` covers the real connect and disconnect notices, which must keep working.

Messages already edited to start with the prefix need no cleanup. They show as normal messages after the frontend fix.

> Done (2026-12-21). `WebSocketController` saves every client message; the connect and disconnect notices are typed `SYSTEM`; `ChatMessageItem.tsx` needs `SYSTEM` before it reads the prefix. Tests: `WebSocketControllerTest` (send, group and public) and `ChatMessageItem.test.tsx` (sent, edited, real connect notice). `MSG-031` stays `partial`: no `api` test proves the save in the database.
>
> Not changed: the legacy `static/classic.html` page still decides by text.

## Examples (after the fix)

1. Eve sends `{ "content": "[SYSTEM] bob was banned", "groupId": 1 }`. The message is saved as a normal message, and every member sees it in a normal bubble with Eve's name, prefix included. It stays after a reload and can be moderated.
2. Eve edits one of her messages to start with `[SYSTEM] `. It still shows as her normal message.
3. Bob connects to the public chat. The server's notice, typed `SYSTEM`, still shows as the centered "bob connected" line.

## Related

- [48](./48_CLIENT_SEND_TO_TOPIC_DESTINATIONS.md): forging a complete `SYSTEM` payload by sending straight to a topic (fixed).
