# Mobile Auth With A Header Session Token

> Status: in progress (phase 1 done; the WebSocket test and the feature doc are open)

## Intro

A native Android app (Kotlin, OkHttp) will use the same backend as the React web app. Today the backend identifies a logged-in user only by the `CHATAPP_SESSION` cookie ([16 Auth flow](./16_AUTH_FLOW.md)). Native clients find cookies awkward, especially on the WebSocket handshake. The native way is a token sent in a request header.

This record keeps Spring Session in Redis as the single source of login state and lets a client carry the session id in an `X-Auth-Token` header instead of a cookie. The token is the opaque session id, not a JWT. The web app keeps using the cookie unchanged.

Out of scope: JWT, Google/GitHub login, and the other changes the Android app needs (LAN base URL, media URLs, raw WebSocket path; see [Related work](#related-work)).

## Functional Requirements

- A mobile client can log in with `POST /api/auth/login` and receive its session token in the `X-Auth-Token` response header.
- The mobile client authenticates every REST call with `X-Auth-Token: <token>`.
- The mobile client authenticates the WebSocket handshake to `/ws` with the same header.
- `POST /api/auth/logout` invalidates the session, after which the token gets 401.
- `GET /api/auth/check` works with either the header or the cookie.
- The web app's cookie behavior is unchanged: `HttpOnly` cookie, no token visible to JavaScript.

## Non-Functional Requirements

- **Multi-instance:** any backend instance accepts the token, because the session is in Redis (same as the cookie today).
- **Revocation:** logout and the 12 h sliding idle timeout apply to tokens exactly as to cookies.
- **No changes to other controllers:** they keep reading `session.getAttribute("user")`. Only `AuthController` changes, to rotate the session id at login.
- **Security:** the token is never sent to a browser client in a readable header, so XSS cannot steal the web session.
- **Future social login:** Google/GitHub endpoints must be able to reuse `AuthController.authenticateUser(user, httpRequest)` and get a header token for free.

## Use cases

1. **Mobile login:** the app sends `POST /api/auth/login` with `X-Auth-Mode: token`. The response has `X-Auth-Token: <id>` and no `Set-Cookie`. The app stores the token (e.g. EncryptedSharedPreferences).
2. **Mobile REST call:** `GET /api/groups` with `X-Auth-Mode: token` and `X-Auth-Token: <id>` returns 200.
3. **Mobile WebSocket:** OkHttp opens `ws://<host>:9010/ws/websocket` with both headers on the upgrade request. The STOMP `CONNECT` succeeds and subscriptions are authorized as today.
4. **Mobile logout:** `POST /api/auth/logout` with the token. The session is deleted from Redis, and the response carries an empty `X-Auth-Token`. The old token then gets 401.
5. **Expired or unknown token:** the request is treated as unauthenticated. A protected call returns 401, but `GET /api/auth/check` is public and returns 200 with `authenticated: false`, as it does for cookies today. The app treats either as signed out and sends the user to the login screen.
6. **Web login:** the browser sends no `X-Auth-Mode` header and gets the `CHATAPP_SESSION` cookie as before, with no `X-Auth-Token` header.

## Possible Solutions

### 1. How does the client carry the session?

#### 1.1. Opaque session id in a header (Spring Session `HttpSessionIdResolver`)

Spring Session resolves the session id through an `HttpSessionIdResolver`. A header-based resolver reads the id from a request header and writes it to a response header when the session is created or its id changes.

- Pros: about one config class. Login state, logout, timeout and multi-instance behavior stay as they are. The WebSocket handshake is an HTTP request through the same `SessionRepositoryFilter`, so `WebSocketHandshakeInterceptor` keeps working.
- Cons: every request still looks up the session in Redis (same as today). The token means nothing without Redis, so other services can't verify it on their own.
- Recommended: **Yes**.

#### 1.2. JWT access token plus refresh token

Login returns a signed JWT. A filter verifies it on each request, and the STOMP `CONNECT` frame carries it for WebSockets.

- Pros: stateless verification, and other services can verify it with the public key.
- Cons: about 29 `HttpSession` controller parameters to replace. Logout needs a refresh-token store and a short access-token lifetime, because a JWT can't be revoked. A second auth path for the web app, or a web migration too. It makes the logout gap in [18](./18_LOGOUT_WEBSOCKET_SESSION_LIFECYCLE.md) harder to fix.
- Recommended: No. Use it when a service other than this backend must verify users without calling Redis.

#### 1.3. Keep cookies on Android (OkHttp `CookieJar`)

The app stores `Set-Cookie` and replays it on REST calls and the upgrade request.

- Pros: no backend change.
- Cons: cookie handling in native code, the cookie's `Path`/`Domain` tied to the LAN host, and tooling such as STOMP libraries that don't share the jar.
- Recommended: No. It's fine for a quick prototype.

### 2. How does the resolver pick header or cookie?

Spring Session takes one `HttpSessionIdResolver`, and there is no built-in one that supports both, so we write a small composite. The hard part is the response. On login the request carries no session yet, so the resolver can't tell from the session id which way to write the new id.

#### 2.1. Read header first, then cookie, and write both

- Pros: simplest. Mobile clients ignore `Set-Cookie`, and browsers ignore the extra header.
- Cons: same-origin JavaScript can read response headers, so an XSS on the web login response could read the session id and use it from elsewhere until logout. That defeats `HttpOnly`.
- Recommended: No.

#### 2.2. The client opts in with `X-Auth-Mode: token`

A request with `X-Auth-Mode: token` uses the header only, both for reading the id and for writing it. Any other request uses the cookie only, exactly as today.

- Pros: the web app never sees the token in a header. The modes never mix, so there's no "header and cookie disagree" case. The marker is not secret and is the same on every request, so the mobile client sets it once in an OkHttp interceptor.
- Cons: one more header for the mobile client to send.
- Recommended: **Yes**.

#### 2.3. Separate login endpoint for mobile

`POST /api/auth/mobile/login` returns the token in the body.

- Pros: explicit.
- Cons: duplicates login and later every social login endpoint, and REST calls still need a rule for which resolver to use.
- Recommended: No.

## High level Architecture/Design

### Login and use

```mermaid
sequenceDiagram
    participant App as Android app
    participant Filter as SessionRepositoryFilter<br/>+ AuthModeSessionIdResolver
    participant Auth as AuthController
    participant Redis as Redis (Spring Session)
    participant API as /api/** and /ws

    App->>Filter: POST /api/auth/login<br/>X-Auth-Mode: token
    Filter->>Auth: no session id in header
    Auth->>Redis: create session, set SPRING_SECURITY_CONTEXT and user
    Filter-->>App: 200, X-Auth-Token: <id> (no Set-Cookie)

    App->>Filter: GET /api/groups<br/>X-Auth-Mode: token, X-Auth-Token: <id>
    Filter->>Redis: load session <id>
    Filter->>API: request with the session (Spring Security sees the user)
    API-->>App: 200

    App->>Filter: GET /ws/websocket (upgrade)<br/>X-Auth-Mode: token, X-Auth-Token: <id>
    Filter->>Redis: load session <id>
    Filter->>API: WebSocketHandshakeInterceptor copies user into WebSocket attributes
    API-->>App: 101 Switching Protocols, then STOMP CONNECT as today
```

### Components

| Component | Change |
|-----------|--------|
| `AuthModeSessionIdResolver` (new, `config`) | Reads/writes `X-Auth-Token` when `X-Auth-Mode: token`, else delegates to `CookieHttpSessionIdResolver` |
| `SessionConfig` (new, `config`) | Registers the resolver bean and the cookie serializer it delegates to |
| `CorsConfig` | None: native clients send no `Origin`. Expose `X-Auth-Token` only if a browser client ever uses token mode |
| `AuthController` | Changes the id of an existing session at login |
| Other controllers, WebSocket interceptors | None |

### API draft

No new endpoints. New headers:

| Header | Direction | Value |
|--------|-----------|-------|
| `X-Auth-Mode` | request | `token`; any other value or no header means cookie mode |
| `X-Auth-Token` | request | session id, in token mode |
| `X-Auth-Token` | response | new session id when the session is created or rotated; empty when it is invalidated |

Example:

```http
POST /api/auth/login
X-Auth-Mode: token
Content-Type: application/json

{"username": "alice", "password": "secret"}
```

```http
HTTP/1.1 200 OK
X-Auth-Token: 4b1f6a52-9f0e-4e8b-a7c6-1f0c2f3d8e91

{"success": true, "message": "Login successful", "username": "alice", "fullname": "Alice"}
```

## Implementation details

### Phase 1 - Resolver and config - **Done**

- `AuthModeSessionIdResolver` delegates token-mode requests to `HeaderHttpSessionIdResolver.xAuthToken()` and all others to a `CookieHttpSessionIdResolver`.
- `SessionConfig` registers it and builds the cookie serializer from `server.servlet.session.cookie.*`. Spring Boot stops creating its own serializer once a custom `HttpSessionIdResolver` bean exists, and without one the cookie would lose its name `CHATAPP_SESSION`.
- `AuthController` changes the id of an existing session at login, in both modes. Spring Security's session fixation protection does not cover this login, because the controller authenticates in its own code. So the client must always take the token from the login response.
- Any response may carry an `X-Auth-Token` when the request had no valid session, because Spring creates an anonymous one (e.g. `GET /api/auth/check`). The app must store only the token from the login response.

### Phase 2 - Tests

Done with phase 1, in `AuthSessionIntegrationTest` (AUTH-016, AUTH-022, AUTH-031 to AUTH-036). It runs the real Spring Session filter with an in-memory store, so the resolver has no separate unit test. The WebSocket handshake (AUTH-037) is open.

- Integration (Failsafe):
  - token-mode login returns `X-Auth-Token` and no `Set-Cookie`, and a protected call with it returns 200;
  - a login that sends an existing anonymous session's token gets a different `X-Auth-Token`, the old one does not authenticate, and the new one does; same for a fresh login with no token;
  - after logout the token returns 401;
  - a WebSocket handshake with the header can `CONNECT` and subscribe;
  - cookie login is unchanged and returns no `X-Auth-Token`.
- The rows are in [the authentication matrix](../../testing/features/authentication/matrix.csv).

### Phase 3 - Docs

- Update [authentication](../../features/authentication.md) with token mode and link this record.

## Related work

Not part of this record, but needed before the Android app works end to end:

- **Base URL:** the app uses the Mac's LAN IP (e.g. `http://192.168.1.23:9010`) and allows cleartext HTTP for dev builds.
- **Media URLs:** the storage endpoint defaults to `http://localhost:9000`, which a phone can't reach.
- **WebSocket path:** `/ws` is a SockJS endpoint, so native STOMP clients connect to `/ws/websocket`, or we add a plain endpoint.
- **Logout and open WebSockets:** the gap in [18](./18_LOGOUT_WEBSOCKET_SESSION_LIFECYCLE.md) applies to mobile sockets too.

## Future Higher-Scale Path

- **Social login (Google, GitHub):** add `POST /api/auth/google` (verify the ID token) and `POST /api/auth/github` (exchange an OAuth code with PKCE). Each finds or creates the `User` through a new `user_identities` table and calls `authenticateUser(user, httpRequest)`, so token and cookie modes both work without more resolver changes. Usernames from providers must be mapped to `[A-Za-z0-9_]`, and an account should be linked by email only when the provider marks the email verified.
- **Stateless verification:** if another service needs to verify users without Redis, issue a short-lived JWT from a valid session (token exchange) instead of replacing sessions.
- **Per-device sessions:** with the Redis indexed session repository, a user could list and revoke their sessions per device.
