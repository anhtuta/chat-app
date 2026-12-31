# Authentication

Users register and log in with a username and password. The server keeps the login in a session stored in Redis and gives the browser an opaque session cookie. A native app can carry the same session id in a header instead. There is no JWT. The same session authorizes REST calls and the WebSocket connection.

## What users can do

- Register a new account.
- Log in and stay logged in for up to 12 hours of inactivity.
- Log out, from the account menu in the sidebar.

The sign-in and register pages can show the password. The register page checks its fields as the user types. Both keep the submit button disabled until the form is complete.

## How it works

1. `POST /api/auth/login` checks the password (BCrypt) in `AuthService`, then `AuthController` stores the Spring Security context and the `user` attribute in the HTTP session. That attribute is a `SessionUser`: only the id and username, never the password hash.
2. Spring Session saves the session in Redis and sets the `CHATAPP_SESSION` cookie. Because the session lives in Redis, every backend instance accepts the same cookie.
3. Each REST request sends the cookie. Spring Security loads the session and requires authentication on `/api/**` and `/ws/**`, except the auth endpoints, the [join-link preview](./group-chat.md) and the media worker's callbacks, which use their own token; controllers get the current user from `CurrentUserService`, which loads the account from the database by the id in the session. An unauthenticated request gets a 401 `ErrorResponse` JSON body.
4. The WebSocket handshake to `/ws` (SockJS + STOMP) also needs the cookie. `WebSocketHandshakeInterceptor` copies `user` from the HTTP session into the WebSocket session attributes, and `WebSocketSecurityChannelInterceptor` requires that attribute on every STOMP frame.

After the handshake, the WebSocket uses that copy of `user`. It does not look up Redis again for each frame. The account is loaded from the database when the user connects, subscribes, sends or disconnects.

### Token mode for native apps

A native app sends `X-Auth-Mode: token` on every request. `AuthModeSessionIdResolver` then uses only the `X-Auth-Token` header for the session id, and ignores and sets no cookie. Every other request uses only the cookie, so the web session id is never in a header that JavaScript can read.

1. The app logs in with `X-Auth-Mode: token` and stores the `X-Auth-Token` of the login response. It must not store the header from other responses: a request without a valid session can get the id of an anonymous one.
2. It sends both headers on every REST call and on the WebSocket handshake. Native STOMP clients connect to `/ws/websocket`, the raw WebSocket path of the SockJS endpoint.
3. After logout or 12 hours without activity, the token stops working. Protected endpoints answer 401, and the auth check answers that nobody is logged in.

## API

| Endpoint | Purpose |
|----------|---------|
| `POST /api/auth/register` | Create an account |
| `POST /api/auth/login` | Log in and set the session cookie, or return `X-Auth-Token` in token mode |
| `POST /api/auth/logout` | Clear the security context and invalidate the session |
| `GET /api/auth/check` | Return whether the current cookie or token is logged in |

## Rules and limits

- New usernames can contain only English letters, digits and underscores, because usernames are part of WebSocket topic names. Older accounts can still log in.
- Session idle timeout: `spring.session.timeout: 12h` (sliding).
- Logging in changes the id of an existing session, so an id known before the login cannot be used after it.
- Cookie name: `CHATAPP_SESSION`, configurable with `CHAT_SESSION_COOKIE_NAME`.
- Every user gets the single app role `ROLE_USER`; nothing checks it. Per-group permissions are in [group roles and permissions](./group-roles-and-permissions.md).
- If the account of an open session is deleted, the auth check reports it as signed out, and API requests that load the account get 401. Endpoints that do not load it, such as the public chat history, still answer until the session expires.
- Failed login or registration returns a 4xx `ErrorResponse` JSON body.

## Known gaps

- Login and registration have no rate limit.
- Logout does not close open WebSocket connections. A socket opened before logout keeps working until it disconnects. Planned fix: [18](../records/tasks/18_LOGOUT_WEBSOCKET_SESSION_LIFECYCLE.md) (draft).

## Records

- [01 Spring Session creation explained](../records/tasks/01_SPRING_SESSION_EXPLANATION.md)
- [16 Auth flow](../records/tasks/16_AUTH_FLOW.md): full HTTP and WebSocket flow with diagrams
- [18 Logout / WebSocket session lifecycle](../records/tasks/18_LOGOUT_WEBSOCKET_SESSION_LIFECYCLE.md)
- [36 API error response](../records/tasks/36_API_ERROR_RESPONSE.md)
- [47 Wildcard username in sidebar subscriptions](../records/bugs/47_WILDCARD_USERNAME_SIDEBAR_SUBSCRIPTION.md)
- [52 Mobile auth with a header session token](../records/tasks/52_MOBILE_HEADER_SESSION_TOKEN.md)
- [55 Frontend UI redesign](../records/tasks/55_FRONTEND_UI_REDESIGN.md): the sign-in and register pages
- [58 The password hash is stored in sessions](../records/bugs/58_PASSWORD_HASH_IN_SESSION.md)
