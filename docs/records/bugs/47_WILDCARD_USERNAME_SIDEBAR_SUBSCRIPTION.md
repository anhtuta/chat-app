# A User Named `*` Receives Everyone's Sidebar Updates

> Status: done

## Current Problem

Anyone can register with the username `*`, then subscribe to `/topic/user.*.group-updates`. They receive the sidebar updates of every user: group ids, group names and message previews from private groups they don't belong to.

Three things combine:

1. `UserRequest` only requires the username to be non-blank, so `*` is accepted.
2. `WebSocketSecurityChannelInterceptor.validateSubscription` compares the username in the topic with the user's own name as plain text. `*` equals `*`, so the subscription is allowed.
3. The brokers read the same text as a pattern. Spring's `SimpleBroker` matches subscriptions with `AntPathMatcher`, and the RabbitMQ topic exchange gets the binding `user.*.group-updates`. The leak therefore covers users on every instance, not only the attacker's.

Related code:

- `AuthService.register`, `UserRequest`
- `WebSocketSecurityChannelInterceptor.validateSubscription`, `GroupAuthorizationService.requireUserTopicAccess`
- `CustomRabbitMQBrokerHandler.routeForDestination`

### Other wildcard subscriptions

`/topic/*`, `/topic/**` and `/topic/group.*` are refused today, so private group topics are not exposed this way. However, `/topic/*` and `/topic/**` pass the security check. They are stopped only because `CustomRabbitMQBrokerHandler.routeForDestination` throws on a destination it has no exchange for. Changing the routing could open that hole without anyone noticing.

That late refusal also has a side effect. `handleSubscribe` records the destination before it throws. When the session disconnects, `handleDisconnect` reaches that entry and throws again, so subscriptions it had not reached yet are never released. Their RabbitMQ bindings stay, and the user can keep counting as online.

## Examples (status quo, before the fix)

1. Eve registers as `*`, logs in and connects.
2. Eve sends `SUBSCRIBE` with `destination:/topic/user.*.group-updates`. It is accepted.
3. Alice writes "salary list attached" in a private group with Bob.
4. After the 3-second buffer, Bob's update goes to `/topic/user.bob.group-updates`. Eve receives it too.

Confirmed with a throwaway test that used the real interceptors and `SimpleBroker`, with the RabbitMQ client mocked: the user `*` received Bob's update, and the binding key `user.*.group-updates` was declared. It has not been run against a real RabbitMQ or over a real WebSocket.

## Possible Solutions

### 1. Allow only known destinations, and refuse pattern characters (chosen)

- How it works: `validateSubscription` first refuses a destination containing `*`, `?`, `#`, `{` or `}`. It then allows exactly three forms, `/topic/public`, `/topic/group.{numeric id}` with membership, and the user's own `group-updates` topic, and refuses everything else.
- Pros: Closes the hole for existing accounts too. The security check no longer depends on the RabbitMQ routing. A refused subscription never reaches `handleSubscribe`, which also removes the disconnect side effect.
- Cons: A new topic must be added to the list.
- Recommended: **Yes**.

### 2. Restrict usernames at registration (chosen, with 1)

- How it works: registration accepts only ASCII letters, digits and underscore: `^[A-Za-z0-9_]+$`. Accented letters, spaces, `.` and `-` are refused.
- Pros: Keeps unsafe names out of every place that builds a topic or key from a username.
- Cons: Does nothing about accounts that already exist, so it is not enough alone.
- Recommended: **Yes**, as a second layer. Apply it to registration only, so existing users can still log in. Login uses the same `UserRequest` class, so the rule can't simply be an annotation on its `username` field.

### 3. Use the user id in the topic instead of the username

- How it works: `/topic/user.{id}.group-updates`.
- Pros: No user-controlled text in destinations.
- Cons: Changes the frontend, the Redis presence keys, the bots and the Gatling scenarios.
- Recommended: **No** for this bug. Use it if usernames ever become editable.

## Implementation details

Phase 1 - Strict subscription check **Done**

- `WebSocketSecurityChannelInterceptor.validateSubscription` refuses pattern characters, then allows only the three known topics. A missing destination is refused too.
- Tests: `RTD-013` and `RTD-021` in the [realtime-delivery matrix](../../testing/features/realtime-delivery/matrix.csv).

Phase 2 - Username rule **Done**

- `AuthService.register` refuses names that don't match `[A-Za-z0-9_]+`, with the message "Username can only contain English letters, digits and underscores". The register page shows it. Login is unchanged.
- Tests: `AUTH-029` in the [authentication matrix](../../testing/features/authentication/matrix.csv).
- The seeded and test users (`u1`, `u2`, …) already match it.

Before rollout, look for existing accounts whose username contains a pattern character. Their sidebar subscription is now refused, which closes their WebSocket connection:

```sql
SELECT id, username FROM users WHERE username ~ '[*?#{}]';
```

## Examples (after the fix)

1. Eve tries to register as `*`. Registration fails with "Username can only contain English letters, digits and underscores".
2. An account named `*` that existed before the fix can still log in. Its `SUBSCRIBE` to `/topic/user.*.group-updates` is refused with "Unsupported subscription destination", and the connection is closed.
3. `/topic/*`, `/topic/**` and `/topic/group.*` are refused by the same check, before they reach the RabbitMQ routing.
4. Alice writes "salary list attached" to Bob. Only Bob receives the update on `/topic/user.bob.group-updates`.

## Related

- [48](./48_CLIENT_SEND_TO_TOPIC_DESTINATIONS.md): the same interceptor didn't check `SEND`.
