# The Password Hash Is Stored in Sessions

> Status: done (DEBT-037 in [technical-debt.md](../../technical-debt.md))

## Current Problem

Login put the whole `User` entity in the HTTP session, and Spring Session writes the session to Redis with Java serialization. `@JsonIgnore` on `User.password` affects only JSON, so the BCrypt hash was stored too.

- Anyone who can read Redis, or a backup of it, gets the hashes of all users with an open session.
- The session kept a copy from login time. Later changes to the account did not show, and a deleted account stayed logged in.
- Changing the `User` class could break every open session.

Related code: `AuthController.authenticateUser`, `WebSocketHandshakeInterceptor`, and every reader of the `user` attribute.

## Examples (status quo, before the fix)

1. Alice logs in. `chatapp:sessions:<id>` in Redis contains her serialized `User`, with the hash of her password.
2. Her account is deleted. Her open session keeps calling the API as Alice until it expires.

## Possible Solutions

### 1. Store only the id and username, and load the user when needed

- How it works: the session holds `SessionUser(id, username)`. Code that needs the full user loads it by id.
- Pros: no secret in Redis, always the current account, and entity changes no longer affect sessions.
- Cons: one more query by primary key per authenticated request.
- Recommended: Yes

### 2. Mark the password field `transient` for serialization

- How it works: Java serialization skips the field.
- Pros: a one-line change.
- Cons: the rest of the entity stays in the session, so it is still outdated and still breaks when the class changes. JPA also needs care to keep mapping the field.
- Recommended: No

## Implementation details

### Phase 1 - Small session user - **Done**

- `AuthController` stores a `SessionUser`, and the WebSocket handshake copies it into the WebSocket session.
- `CurrentUserService` loads the user from the database. REST endpoints that need the user call it on each request, and answer 401 if the account no longer exists. `GET /api/auth/check` then reports the session as signed out. Endpoints that do not need the user, such as `GET /api/messages/public`, do not check the account.
- On a WebSocket, the user is loaded for connect, subscribe, send and disconnect. Other frames only check that the session has a user, without a query.
- `User` is no longer `Serializable`, so putting it in a session again fails at once instead of leaking the hash.

Rollout:

- The Redis namespace changed from `chatapp` to `chatapp:v2`, because old sessions hold a class the new code does not expect. **Everyone has to log in again once.**
- Old sessions still contain hashes until they expire, at most 12 hours after their last use. To remove them at once, stop all old instances and delete the keys matching `chatapp:sessions:*`.
- Do not run old and new instances side by side: they do not see each other's sessions.

## Examples (after the fix)

1. Alice logs in. Redis holds her id and username, and no hash.
2. Her full name changes. `GET /api/auth/check` returns the new name without a new login.
3. Her account is deleted. Her next request that needs the account, such as `GET /api/groups`, gets 401, and the frontend shows the login page.
4. Alice is kicked from a group. Her subscriptions are still found by username and ended.

Tests: AUTH-030 in the [authentication matrix](../../testing/features/authentication/matrix.csv), and `RabbitMQSubscriptionInterceptorTest` for example 4.

## Known limit

- The username in the session is a copy. It cannot be changed today; a rename feature would have to update or end open sessions.
- An open WebSocket still outlives logout ([18](../tasks/18_LOGOUT_WEBSOCKET_SESSION_LIFECYCLE.md)).
