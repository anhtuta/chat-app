# Text Sent While Disconnected Is Lost

> Status: done (DEBT-029 in [technical-debt.md](../../technical-debt.md))

## Current Problem

Text messages are sent over the WebSocket. While it was disconnected, `ChatPage.sendMessage` returned without sending and without telling anyone. `ChatMessageComposer` cleared the message box anyway, and the Send button stayed enabled.

## Examples (status quo, before the fix)

1. Alice's connection drops, and the header shows "Reconnecting".
2. She types a message and presses Enter. The box empties, but the message is never sent and she sees no error.

Confirmed with tests (MSG-037) that fail on the old code.

## Possible Solutions

### 1. Keep the text until it is sent, and disable Send while disconnected

- How it works: `onSendMessage` returns whether the message was sent. The composer clears the box only then.
- Pros: small, and nothing is lost silently.
- Cons: the user has to press Send again after reconnecting.
- Recommended: Yes

### 2. Queue messages and send them after reconnecting

- How it works: keep unsent messages in a list and send them when the connection is back.
- Pros: the user does nothing.
- Cons: needs a pending state in the chat, and an id per message so that a retry does not send it twice.
- Recommended: No, not for this bug. It is the next step if offline use matters.

## Implementation details

### Phase 1 - Keep unsent text - **Done**

- While disconnected, the Send button is disabled for text, and Enter does nothing. The existing banner explains why.
- If the connection drops just before sending, the send returns `false` and the text stays.
- Attachments can still be sent while disconnected, because they are uploaded over HTTP.

## Examples (after the fix)

1. Alice types while disconnected and presses Enter. The text stays, and the Send button is disabled.
2. The connection comes back. She presses Enter, and the message is sent once.

Tests: MSG-037 in the [messaging matrix](../../testing/features/messaging/matrix.csv).

## Known limit

- "Sent" means handed to the open connection. The server does not confirm a message, so one can still be lost if the connection has died but the browser has not noticed yet, or if the server refuses it.
- The text belongs to the open page. It is not saved when the page is reloaded.
