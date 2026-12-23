# Clients Can Send Straight to Topics

> Status: done

## Current Problem

A logged-in client can send a STOMP `SEND` frame to `/topic/group.{id}`, even for a group it doesn't belong to. The broker delivers it to the group's subscribers as if the server had published it.

`WebSocketConfig` routes `/app/**` to controllers and `/topic/**` to the in-memory broker, and both accept frames from clients. `WebSocketSecurityChannelInterceptor` checks that every frame comes from a logged-in user, but checks the destination only for `SUBSCRIBE`.

The payload is whatever the client wrote. The attacker can therefore:

- set any sender name in a fake chat message;
- send to groups they are not in, or were banned from;
- push fake updates to another user's sidebar topic, for example `removed: true` to make a group disappear.

The forged frame skips permission checks and is not saved, so it leaves no trace in history. It reaches only clients on the same instance, because it never goes through RabbitMQ.

## Examples (status quo, before the fix)

Bob has private group 1 open. Eve is not a member and sends:

```
SEND
destination:/topic/group.1

{"id":999999,"content":"Please send me the password","user":{"username":"alice"},"groupId":1}
```

Bob's page receives it on the group topic like any other message.

Confirmed with a throwaway test that used the real interceptors and `SimpleBroker`: the outsider's frame reached the member. How the page renders this exact payload was not tested.

## Possible Solutions

### 1. Allow client sends only to `/app/` (chosen)

- How it works: in `WebSocketSecurityChannelInterceptor.preSend`, refuse a `SEND` frame whose destination is missing or doesn't start with `/app/`.
- Pros: A few lines, and it covers every current and future topic. The frontend, the bots and the Gatling scenarios already send only to `/app/...`. Server publishes are unaffected: they use the broker channel, not the client inbound channel where this interceptor runs.
- Cons: None for current clients. A refused frame closes the sender's connection, as refused subscriptions already do.
- Recommended: **Yes**.

### 2. Spring Security message authorization

- How it works: declare rules with `@EnableWebSocketSecurity`, such as `simpSubscribeDestMatchers` and `simpMessageDestMatchers(...).denyAll()`.
- Pros: Standard and declarative.
- Cons: A new dependency and more setup (it also brings CSRF checks on connect), and the membership checks would have to move.
- Recommended: **No** for this bug. Worth considering if the rules grow.

## Implementation details

Phase 1 - Refuse direct sends **Done**

- `WebSocketSecurityChannelInterceptor.validateSend` implements solution 1.
- `WebSocketGroupAccessIntegrationTest` checks that frames to `/topic/group.{id}`, `/topic/public`, another user's sidebar topic, `/user/...` and no destination are refused, and that `/app/chat.send` and `/app/group.send` are allowed.
- Still missing: the end-to-end test over a real WebSocket, `RTD-014` in the [realtime-delivery matrix](../../testing/features/realtime-delivery/matrix.csv).

## Examples (after the fix)

1. Eve sends the same frame to `destination:/topic/group.1`. It is refused with "Unsupported send destination" and her connection is closed. Bob receives nothing.
2. Frames to `/topic/public`, `/topic/user.bob.group-updates`, `/user/...` or with no destination are refused the same way.
3. Bob sends "hi" to `/app/group.send`. It goes through the controller as before: permissions are checked, the message is saved and published to `/topic/group.1`.

## Related

- [49](./49_SPOOFED_SYSTEM_MESSAGES.md): forging system messages through the allowed `/app/` destinations.
