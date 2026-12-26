# Technical Debt, Security, and Architecture Audit

Audit date: 2026-09-07  
Last verified: 2026-12-26, against `dd52202`  
Scope: `chat-app-backend`, `chat-app-frontend`, `media-processing`, `bot-simulator`, `e2e`, deployment configuration, database migrations, tests, and architecture documentation.  
Method: every finding was re-read against current source and configuration. Test suites and dependency audits were re-run, and origin handling was probed through the real security filter chain. See [Verification performed](#verification-performed).

## Executive summary

Of the 48 original findings, **6 are resolved** and **42 remain**, 15 of them partly fixed or mitigated. Since the audit the project gained CI, server-side subscription revocation, a connected media worker, Vite with strict TypeScript, and much wider test coverage.

It is still not production-ready. Release blockers:

1. Non-health Actuator endpoints are unauthenticated (DEBT-001).
2. Media completion trusts the client-declared size (DEBT-004).
3. Malware scanning always succeeds (DEBT-005).

Three findings became more important than the original audit suggested:

- **DEBT-036:** public chat history returns the *oldest* 100 messages, so newer ones disappear on reload.
- **DEBT-037:** the `User` stored in the Redis session includes the BCrypt password hash.
- **DEBT-005:** the placeholder scan also sleeps one second per attachment inside a database transaction.

Two were overstated: `CorsFilter` already rejects foreign origins on `/api/**` and `/ws/**` (DEBT-008, DEBT-014).

## Status overview

| Priority | Open | Partly fixed |
|---|---|---|
| **P0** | 001, 004, 005 | |
| **P1** | 009, 013, 015, 017, 018, 036 | 007, 011 |
| **P2** | 020, 021, 022, 024, 025, 026, 027, 028, 030, 031, 037 | 008, 010, 012, 016, 019, 023, 029, 032, 035 |
| **P3** | 038, 039, 040, 042, 043, 044, 048 | 014, 033, 041, 045 |

Resolved: 002, 003, 006, 034, 046, 047 (see [Resolved findings](#resolved-findings)).

Priority changes since the audit:

| Finding | Change | Reason |
|---|---|---|
| 036 | P3 → P1 | Newer public messages are lost from history, not merely unpaginated |
| 037 | P3 → P2 | Password hash is serialized into Redis |
| 008 | P1 → P2 | Foreign origins are already rejected |
| 010 | P1 → P2 | Group loads are guarded; only the public load is not |
| 012 | P1 → P2 | The worker is the only owner of derived keys |
| 016 | P1 → P2 | Create React App is gone; the critical advisories are not in the browser bundle |
| 019 | P1 → P2 | CI exists |
| 014 | P1 → P3 | Foreign-origin handshakes are already rejected |
| 033 | P2 → P3 | One build path remains |

## Priority definitions

- **P0 — Critical:** credible confidentiality, integrity, availability, or release-blocking exposure. Fix before production access.
- **P1 — High:** likely security/reliability incident or major scale/deployment failure. Schedule immediately after P0.
- **P2 — Medium:** material correctness, operability, maintainability, or performance debt.
- **P3 — Low:** hardening, cleanup, and smaller consistency gaps.

Backend paths below are relative to `chat-app-backend/src/main/java/com/hello/chatapp/`, worker paths to `media-processing/src/main/java/com/hello/mediaprocessing/`, and frontend paths to `chat-app-frontend/src/`, unless they start with a module name.

## P0 — Critical

### DEBT-001: Non-health Actuator endpoints are publicly accessible

**Status:** open

**Evidence**

- `config/SecurityConfig.java:64` ends with `anyRequest().permitAll()`; only `/api/**` and `/ws/**` need a login. An anonymous request to `/actuator/threaddump` or `/actuator/prometheus` passes the security chain, while `/api/groups` gets 401.
- `chat-app-backend/src/main/resources/application.yaml:50` exposes `metrics`, `prometheus`, `threaddump`, and `metrics-tags`.

**Impact:** anonymous callers can read thread state, internal metrics, and route behavior. Thread dumps are also expensive enough to help a denial of service.

**Remediation:** expose only health publicly. Put management endpoints on an internal port or network, or require an administrative identity for `/actuator/**`. Prometheus scrapes `/actuator/prometheus`, so give it access at the same time.

**Acceptance criteria**

- Anonymous requests to Prometheus, metrics, and thread-dump endpoints return 401/403 or are unreachable.
- Security tests cover each exposed management endpoint.

### DEBT-004: Media size limits are bypassable at upload completion

**Status:** open

**Evidence**

- `service/MediaUploadSessionService.java:364` validates only the client-declared `sizeBytes`, at prepare time.
- `MediaUploadSessionService.java:418` checks only that the object exists, and line 518 stores the declared size as the real one.
- `storage/ObjectStorageProvider.java` has no method that returns an object's size.

**Impact:** a client can declare a small file and upload a much larger one, consuming storage, bandwidth, worker disk, and transcoding capacity beyond the limits.

**Remediation:** return object metadata from storage, and check the actual size against the declaration and the per-type maximum before scanning or publishing. Apply it to multipart completion too.

**Acceptance criteria**

- Oversized and mismatched objects are rejected and removed or quarantined.
- Integration tests use real object-storage metadata.

### DEBT-005: Malware scanning is a production no-op

**Status:** open

**Evidence**

- `service/NoOpMalwareScanService.java` is the only implementation and always succeeds. Attachments are then stored as `SCAN_PASSED`.
- It sleeps one second per attachment. `MediaUploadSessionService.java:247` calls it inside the completion transaction, which holds row locks. An image message may have 50 attachments, so one completion can hold a database connection for about 50 seconds.
- Any `image/*` type is accepted, including SVG (`docs/features/media-messages.md`, Known gaps).

**Impact:** malware can be distributed through signed download URLs, and large image batches can exhaust the connection pool.

**Remediation:** quarantine uploads until a real scanner returns a durable result, and fail closed on timeout or error. Run the scan outside the transaction, as drafted in [record 33](records/bugs/33_MEDIA_SCAN_AND_COMPLETE_TX.md).

**Acceptance criteria**

- Infected, timeout, and scanner-unavailable cases never become downloadable messages.
- Scan status is persisted and auditable.
- No database transaction is open while a scan runs.

## P1 — High

### DEBT-007: Failed worker jobs have no retry or dead-letter queue

**Status:** partly fixed. Failures now reach the backend: `MediaProcessingJobHandler.java:268-283` sends a `PROCESSING_FAILED` result, which `MediaProcessingResultService` stores and republishes.

**Remaining evidence**

- The result is reported only when `media-processing.callback.enabled` is true. The default is false, which only logs it.
- `messaging/MediaProcessingJobConsumer.java:39,49` ignores the returned status, so a failed job counts as handled. A transient storage error is therefore final.
- `max-retries=3` is configured but never read.
- `config/RabbitMQConfig.java:43,72` declares both job queues without a dead-letter exchange, and no requeue policy is set. If the callback itself fails, nothing in the repository guarantees that the job is kept.

**Impact:** a brief outage permanently fails a video, or leaves it pending when the callback is what failed.

**Remediation:** separate transient from permanent failures, define explicit ACK/NACK/DLQ behavior, and use a bounded retry.

**Acceptance criteria**

- Transient failures retry up to the configured limit.
- Permanent failures and failed callbacks enter a DLQ.
- Consumer integration tests assert queue behavior.

### DEBT-009: Read cursors can regress and create a write storm

**Status:** open; fix drafted in [record 41](records/tasks/41_READ_CURSOR_WRITE_SCALING.md)

**Evidence**

- `pages/ChatPage.tsx:289` sends an acknowledgement whenever the last visible message changes, and allows overlapping requests.
- `service/GroupService.java:223` stores the incoming cursor with no "only move forward" condition. A `null` cursor clears it.

**Impact:** out-of-order requests bring unread badges back, and busy groups cause excessive HTTP and database load.

**Remediation:** a monotonic database update, plus client coalescing with at most one in-flight request per group.

**Acceptance criteria**

- An older cursor never overwrites a newer one across tabs or devices.
- Concurrency and sustained-message load tests cover the path.

### DEBT-011: The media pipeline is not deployed or durable end to end

**Status:** partly fixed. The backend publisher, worker, callback, and original cleanup are connected for videos and images.

**Remaining evidence**

- The worker is not in `docker-compose.yml`, and `MEDIA_PROCESSING_ENABLED`, the worker, and the callback all default to off.
- With processing off, videos still start as `PROCESSING_PENDING` (`MediaUploadSessionService.java:533`) and nothing ever finishes them.
- A job whose publish fails after commit is logged and never sent again (`service/RabbitMediaProcessingService.java:88`).

**Impact:** a default Compose deployment never processes media, and a broker outage loses jobs.

**Remediation:** add the worker to Compose and build the durable outbox planned as Phase 13 of [record 29](records/tasks/29_MEDIA_PROCESSING_SERVICE.md).

**Acceptance criteria**

- A Compose integration test uploads a video and reaches `MEDIA_READY` or `PROCESSING_FAILED`.
- Delivery is idempotent across retries.

### DEBT-013: Authentication and abuse controls are incomplete

**Status:** open. A Redis-backed `RateLimitService` now exists, but only the join-link preview uses it.

**Evidence**

- `dto/UserRequest.java` requires only a non-blank username and password. New usernames are limited to letters, digits, and underscores, but there is no password policy.
- Login and registration have no throttling or lockout.
- `controller/AuthController.java:125-142` authenticates without rotating the session ID. Rotation is planned in [record 52](records/tasks/52_MOBILE_HEADER_SESSION_TOKEN.md) (draft).
- Message sends and upload preparation have no per-user limit.

**Impact:** credential stuffing, spam, message floods, and possible session fixation are not controlled.

**Remediation:** apply `RateLimitService` to login, registration, sending, and upload preparation. Add a password policy and rotate the session ID at login.

**Acceptance criteria**

- Limits return 429 with retry metadata.
- Login rotates the session identifier.

### DEBT-015: Authenticated users can enumerate users and live WebSocket topology

**Status:** open

**Evidence**

- `controller/GroupController.java:51` returns every user through `/api/groups/users` (`GroupService.java:113`). The create-group dialog depends on it.
- `controller/WebSocketInspectorController.java` exposes usernames, session IDs, destinations, and subscription IDs to any logged-in user.

**Impact:** leaks the user directory, online presence, private group IDs, and connection topology.

**Remediation:** replace the global directory with a scoped search. Restrict the inspector to a disabled-by-default dev or admin profile.

**Acceptance criteria**

- Ordinary users cannot retrieve global user or connection inventories.

### DEBT-017: Default deployment cannot initialize an empty database

**Status:** open. The manual `make db.migrate` step is now documented, and the ephemeral E2E stack migrates itself.

**Evidence**

- `application.yaml:14,17` combines `ddl-auto: validate` with Flyway disabled.
- `docker-compose.yml` has no migration job; only `docker-compose.e2e.yml` enables Flyway, on `instance-1`.

**Impact:** a fresh `make start` fails until someone migrates by hand, and rolling deployments can mix schema versions.

**Remediation:** choose one migration owner: an init job or one controlled application instance.

**Acceptance criteria**

- A clean-volume deployment boots without manual steps.
- Migration compatibility is tested before rollout.

### DEBT-018: Known default credentials and publicly bound infrastructure ports

**Status:** open. RustFS now binds to loopback; the rest is unchanged.

**Evidence**

- Defaults such as `5555`, `redis123`, `guest`, `minioadmin`, `rustfslocal`, and Grafana `admin` remain in application configuration and Compose.
- `MEDIA_PROCESSING_CALLBACK_TOKEN` defaults to `change-me-in-production`. When processing is enabled, that token is the only protection on `/api/internal/media-processing/**`.
- Compose publishes PostgreSQL, Redis, RabbitMQ (with management), Prometheus, and Grafana on all interfaces.

**Impact:** copying local configuration to a reachable host compromises data, sessions, queues, and monitoring.

**Remediation:** require secrets outside a clearly named local profile and bind local ports to `127.0.0.1`.

**Acceptance criteria**

- Production configuration fails fast when secrets are absent or equal known defaults.
- Infrastructure is not internet-addressable.

### DEBT-036: Public history returns the oldest 100 messages

**Status:** open; raised from P3

**Evidence:** `repository/MessageRepository.java:21` selects public message IDs with `ORDER BY m.timestamp ASC LIMIT 100`, and `MessageHistoryService.getPublicMessages` returns exactly those.

**Impact:** once the public room has more than 100 messages, newer ones appear in realtime but vanish on reload. There is no way to page to them.

**Remediation:** return the latest page and add the cursor pagination that group history already has.

**Acceptance criteria**

- With more than 100 public messages, a reload shows the newest ones.
- Older messages can be reached by paging.

## P2 — Medium

### DEBT-008: Cookie-authenticated APIs opt out of CSRF protection

**Status:** partly mitigated. `CorsFilter` returns 403 to `/api/**` and `/ws/**` requests with a foreign or `null` `Origin`, which browsers send on cross-origin writes.

**Remaining evidence**

- `config/SecurityConfig.java:43` ignores CSRF for `/api/**` and `/ws/**`, so the origin check is the only application-level defense.
- `SameSite`, `Secure`, and `HttpOnly` are not set in `application.yaml` and rely on framework defaults.
- No committed test protects the origin behavior.

**Remediation:** use Spring's SPA CSRF token pattern, or document origin checking as the chosen defense. Set the cookie attributes explicitly.

**Acceptance criteria**

- Hostile-origin writes are covered by a regression test.
- Cookie attributes are explicit.

### DEBT-010: A late public-chat response can overwrite the active group

**Status:** partly fixed. Group loads now check the active chat before changing state (`pages/ChatPage.tsx:481`).

**Remaining evidence:** `ChatPage.tsx:449-460` (`loadMessages`) has no such check. Opening the public chat and quickly switching to a group can show public messages under the group's header. It also clears the group's loading state early.

**Remediation:** apply the same check to `loadMessages`.

**Acceptance criteria:** a deterministic test switches from public to a group before the public response arrives.

### DEBT-012: Cross-service contracts are duplicated

**Status:** partly fixed. Only the worker derives object keys, and each side has its own serialization tests.

**Remaining evidence:** the job, result, status, and target types are defined separately in both modules. No shared schema or fixture proves that they agree.

**Remediation:** share versioned JSON fixtures or a schema between both builds.

**Acceptance criteria:** both builds test against the same serialized examples.

### DEBT-016: Frontend dependencies contain known vulnerabilities

**Status:** partly fixed. Create React App is gone, and advisories fell from 59 to 28.

**Remaining evidence**

- `pnpm audit --prod`: 19 advisories (2 critical, 9 high, 8 moderate). All dependencies: 28 (3 critical, 13 high, 11 moderate, 1 low).
- Runtime: `react-router` and `react-router-dom` 6.30.2, and `@remix-run/router` 1.23.1, have open-redirect, XSS, and ReDoS advisories. The app uses no loaders or `redirect()`, and the login redirect is sanitized by `getSafeInternalPath`, so exposure looks limited.
- Both critical production advisories are in `websocket-driver` 0.7.4, pulled in by `sockjs-client` for Node. It does not appear in the local browser bundle.

**Remediation:** upgrade React Router, then record the accepted residuals.

**Acceptance criteria**

- No critical or high advisories in code shipped to the browser.
- CI fails on newly introduced severe runtime issues (see DEBT-019).

### DEBT-019: CI does not enforce a complete release gate

**Status:** partly fixed. Pull requests run backend unit and H2 tests, worker tests, frontend lint/typecheck/tests, and an E2E smoke run. A weekly workflow runs mutation, multi-instance, Docker-backed, and Gatling suites.

**Remaining evidence**

- The PR workflow is not a required check on `main` (`docs/testing/execution-policy.md`).
- No dependency, container, or secret scanning.
- `bot-simulator` is not built, and there is no contract test between backend and worker.

**Remediation:** make the PR workflow required, add scanning, and build `bot-simulator`.

**Acceptance criteria:** `main` cannot receive a change with failing checks or a new severe advisory.

### DEBT-020: Media worker deduplication is single-node and unbounded

**Status:** open

**Evidence:** `service/InMemoryMediaProcessingJobDeduplicationStore.java` keeps job IDs in a JVM map and never evicts completed entries.

**Impact:** several workers can process the same media, and a long-lived worker leaks one entry per job.

**Remediation:** a durable lease keyed by media operation, with expiry.

### DEBT-021: Worker source downloads have no size limit

**Status:** open

**Evidence:** `storage/S3ObjectStorageDownloader.java:75-81` reads the object metadata but copies the whole stream to disk without checking its length.

**Impact:** together with DEBT-004, an oversized object can fill the worker's disk.

**Remediation:** reject objects above a configured limit before download, and cap the stream.

### DEBT-022: Worker configuration advertises controls that do nothing

**Status:** open

**Evidence:** `config/MediaProcessingWorkerProperties.java:34,37` defines `consumerConcurrency` and `maxRetries`, which no production code reads. The `JOB_TABLE` and `OUTBOX` handoff modes have no implementation.

**Impact:** operators can believe they changed throughput or retries when nothing changed.

**Remediation:** wire and test each setting, or remove it.

### DEBT-023: Subprocess lifecycle and output capture are insufficiently bounded

**Status:** partly fixed. The transcoder and the image command runner now kill the process when interrupted.

**Remaining evidence**

- `FfprobeVideoMetadataExtractor`, `FfmpegVideoPosterGenerator`, and `FfmpegVideoMobileRenditionGenerator` (in `service/`) do not kill the process when interrupted.
- All runners read output with an unbounded `readAllBytes()` on the common thread pool.

**Impact:** cancellation can leave orphan processes, and hostile media can produce very large diagnostics.

**Remediation:** use one shared runner with capped output, a dedicated executor, and cleanup on every exit path.

### DEBT-024: Media retention is configuration-only

**Status:** open

**Evidence**

- `chat.media.retention-days` is returned to clients, but no cleanup job or storage lifecycle rule uses it.
- Deleting a message does not delete its storage objects.

**Impact:** storage grows without limit, and users are told about a retention period that does not exist.

**Remediation:** storage lifecycle rules plus database reconciliation, with cleanup failures reported.

### DEBT-025: Message mapping performs synchronous object-store HEAD requests

**Status:** open. The 480p rendition added a fourth possible check.

**Evidence:** `dto/MessageResponseMapper.java:96-98,130` checks that each derived object exists, for every attachment on every read.

**Impact:** each attachment adds up to four storage calls to history reads and republishing.

**Remediation:** trust the persisted keys. `MediaProcessingResultService` already verifies the objects before saving them.

### DEBT-026: Cross-instance publish failures are swallowed

**Status:** open

**Evidence**

- `config/CustomRabbitMQBrokerHandler.java:263` logs publish failures and returns normally.
- `listener/DynamicRabbitMQListener.java:122` logs processing failures with no retry.
- `service/GroupSubscriptionRevocationService.java` logs a failed revocation publish. Other instances then keep the removed user's subscription until it disconnects.

**Impact:** users on other instances silently miss messages, and access revocation can be incomplete during a broker outage.

**Remediation:** publisher confirms, failure metrics and alerts, and a retry for revocations.

### DEBT-027: WebSocket lifetime is not tied to login

**Status:** open; fix drafted in [record 18](records/tasks/18_LOGOUT_WEBSOCKET_SESSION_LIFECYCLE.md)

**Evidence:** on logout, `context/WebSocketProvider.tsx:157` ends only the personal subscription. `disconnectWebSocket()` runs only on unmount, and the provider stays mounted. The server does not close the socket either.

**Impact:** the connection stays authenticated as the previous user, who may differ from the next one to log in on that tab.

**Remediation:** disconnect on logout, reconnect after login, and close the user's sockets on the server.

### DEBT-028: Theme changes remount the authenticated chat tree

**Status:** open

**Evidence:** `App.tsx:112` defines `RequireAuth` inside `AppRoutes`. Each theme change re-renders `AppRoutes` and creates a new component type.

**Impact:** changing the theme drops loaded messages, pagination, drafts, and pending uploads.

**Remediation:** move the guard to module scope and add a state-preservation test.

### DEBT-029: Messages sent while disconnected are lost

**Status:** partly fixed. The header now shows a reconnect banner and connection state.

**Remaining evidence:** `ChatPage.tsx:546` returns silently when disconnected, but `components/chat-area/ChatMessageComposer.tsx:60` has already cleared the input. The send button stays enabled.

**Impact:** the user's text disappears without an error.

**Remediation:** keep the draft unless the send succeeds, and disable send while disconnected.

### DEBT-030: Join secrets are placed in URLs

**Status:** open. The public invite preview added another endpoint with the token in its path.

**Evidence:** `/join/:token`, `GET /api/groups/join-links/{token}/preview`, and `POST /api/groups/join-links/{token}/join`. Login redirects can also carry the token in a query parameter.

**Impact:** tokens can leak through browser history, proxy logs, and screenshots.

**Remediation:** read the token once, remove it from the URL with `replaceState`, and send it in a request body.

### DEBT-031: WebSocket payload validation and error delivery are incomplete

**Status:** open

**Evidence**

- `dto/MessageRequest.java` has no constraints, and the WebSocket handlers do not validate it. Message editing requires content but has no maximum length.
- `exception/GlobalExceptionHandler.java:124` only logs `ForbiddenException` from WebSocket handlers; the client gets no error.

**Impact:** blank messages can be stored, and clients cannot tell a rejected message from a lost one.

**Remediation:** validate the DTOs, set a maximum length, and send errors to a per-user destination.

### DEBT-032: Default logs expose application data

**Status:** partly fixed. Compose sets application logging to INFO and turns SQL logging off.

**Remaining evidence**

- Outside Compose, `application.yaml:15,71` defaults to SQL logging and DEBUG.
- At DEBUG, `interceptor/WebSocketSecurityChannelInterceptor.java:82` logs full inbound payloads.
- `services/websocket.ts:56,116` logs every STOMP frame and message to the browser console, including in production builds.
- `config/EarlyPropertyPrinter.java:27` logs the storage access key ID.

**Remediation:** make INFO the default, log frames only in development, and stop logging the access key.

### DEBT-035: Test coverage misses high-risk integration paths

**Status:** partly fixed. The frontend grew from 10 to 27 test files. Revocation, roles, and membership races now have backend and E2E tests, and E2E runs in CI.

**Remaining evidence**

- `WebSocketProvider`, `services/api.ts`, and multipart upload have no direct tests.
- The worker has no RabbitMQ consumer test.
- `bot-simulator` has no tests.
- Nothing covers Actuator access or hostile origins.

**Remediation:** add these alongside the fix for each related finding.

### DEBT-037: The `User` entity, with its password hash, is stored in sessions

**Status:** open; raised from P3

**Evidence:** `controller/AuthController.java:141` puts the entity in the Redis-backed session, and `interceptor/WebSocketHandshakeInterceptor.java:40` copies it to the WebSocket session. `entity/User.java:38` hides the password from JSON only, so Java serialization includes the hash.

**Impact:** anyone who can read Redis gets password hashes, session data goes stale, and entity changes can break existing sessions.

**Remediation:** store only the user ID and username, and reload current state when needed.

## P3 — Low

### DEBT-014: WebSocket origin configuration contradicts HTTP CORS

**Status:** mitigated. `config/WebSocketConfig.java:83` allows every origin, but `CorsConfig` also covers `/ws/**`, so a foreign-origin handshake gets 403 before it reaches the endpoint. Remaining: use one environment-driven allowlist for both (`CorsConfig.java:17` hardcodes two localhost origins) and add a regression test. Removing the `/ws/**` CORS mapping today would silently open the endpoint.

### DEBT-033: Legacy pages and generated output are committed

**Status:** partly fixed. The broken `copy-to-spring.sh` is gone, `build:spring` is the only build path, and bundles are git-ignored. Remaining: the generated `static/index.html` is tracked and refers to ignored hashed bundles, so it changes on every build. `classic.html`, `classiclogin.html`, and `classicregister.html` are still served.

### DEBT-038: Frontend API error handling is inconsistent

**Status:** open. `login`, `register`, and `checkAuth` parse JSON regardless of status, and `services/api.ts:741` handles 401 with a full page load that loses the current route. Centralize typed errors and route-aware reauthentication.

### DEBT-039: No frontend error boundary exists

**Status:** open. An uncaught render error blanks the whole SPA. Add route-level boundaries with recovery and telemetry.

### DEBT-040: Long message lists are not virtualized

**Status:** open. All loaded messages stay in the DOM. Add virtualization before large-history usage.

### DEBT-041: A group profile change can discard draft edits

**Status:** partly fixed. The form is hidden while details load, so the original race is gone. Remaining: `components/group-details/GroupDetailsPanel.tsx:75` resets the form when another member changes the group's name or description, discarding unsaved edits.

### DEBT-042: Last local media result is process-global

**Status:** open, but only when the local trigger is enabled, which is now off by default. A concurrent request can make another's result come back empty. Return the result directly from the handler.

### DEBT-043: Health checks are liveness-only

**Status:** open. Backend and worker `/health` always return `UP`, and Compose uses the backend one for its health check. The worker does verify storage at startup. Split readiness from liveness and keep dependency checks bounded.

### DEBT-044: Monitoring does not represent multi-instance topology

**Status:** open. `chat-app-backend/docker/prometheus.yml` scrapes one host target; the other instances are commented out and the worker is missing. Use service-network targets and alert on missing instances.

### DEBT-045: Some container images are not pinned

**Status:** partly fixed. RustFS, MinIO, rclone, and the AWS CLI are pinned by digest. Prometheus and Grafana still use `latest`.

### DEBT-048: Product/privacy policies are implicit

**Status:** open. Users can be added to groups without consent, everyone can list the global directory (DEBT-015), and retention is not enforced (DEBT-024). Document the policy and encode it in authorization and data-lifecycle tests.

## Resolved findings

| Finding | Resolution | Residual |
|---|---|---|
| **DEBT-002:** clients could spoof system messages | The `[SYSTEM]` prefix branch was removed ([record 49](records/bugs/49_SPOOFED_SYSTEM_MESSAGES.md)), and clients can no longer send directly to topics ([record 48](records/bugs/48_CLIENT_SEND_TO_TOPIC_DESTINATIONS.md)) | The legacy `classic.html` still decides by text (DEBT-033) |
| **DEBT-003:** kicked or banned users kept group subscriptions | `GroupSubscriptionRevocationService` ends them on every instance after commit, and a re-check covers the subscribe race ([record 15](records/tasks/15_GROUP_ROLES_AND_PERMISSIONS.md)) | Incomplete on other instances if the broker publish fails (DEBT-026) |
| **DEBT-006:** unauthenticated media trigger was on by default | `media-processing.local-trigger.enabled` defaults to false, and the controller is not registered without it | No authentication or bucket allowlist when enabled, so keep it to local use |
| **DEBT-034:** unsupported frontend toolchain | Vite 8, Vitest 5, TypeScript 5.9 with `strict: true` ([record 14](records/tasks/14_FRONTEND_TYPESCRIPT_MIGRATION.md)) | None |
| **DEBT-046:** fragile ignore rules | Module `.gitignore` files cover environment files, Node output, build output, and `docker/data` | None found |
| **DEBT-047:** stale operational documentation | `docs/features/` describes current behavior with known gaps, draft and in-progress records carry a status, and the `make` targets named in the feature, testing, and README docs exist | Commands are not checked in CI; older records were not re-checked |

## Architectural inconsistencies to resolve

- **Media-processing ownership:** the worker is the production owner, but it is off by default, absent from Compose, and has no durable handoff. The unused `AsyncMediaProcessingService` remains only for reference.
- **API security posture:** the origin allowlist, WebSocket wildcard, disabled CSRF, and implicit cookie settings are safe only in combination. They need one documented browser threat model.
- **Deployment ownership:** migrations do not run in the default deployment, and monitoring does not observe the multi-instance setup.

System-event ownership and lifetime authorization of subscriptions, both listed in the original audit, are resolved.

## Verification performed

Run on 2026-12-26:

- Frontend: lint and typecheck clean; **249 tests passed in 27 files**.
- Backend unit tests: **225 passed**. The JDK 25 Mockito failure from the original audit no longer occurs.
- Backend integration tests on H2: **101 passed**.
- Media-processing: **78 passed**.
- Dependency audits: frontend 28 advisories (19 in production dependencies); `e2e` none.
- Security probe (temporary, not committed): requests from a foreign origin to `/api/groups`, `/ws/info`, and a SockJS WebSocket path returned 403 `Invalid CORS request`. The same WebSocket path from an allowed origin returned 401. Anonymous Actuator requests were not blocked by the security chain.

Not run: Docker-backed integration tests, Playwright, Gatling, and `bot-simulator`. The security probe used Spring's MVC test slice, not a deployed server.

## Recommended remediation sequence

### Phase 0: Close the release blockers

1. Lock down Actuator (001).
2. Enforce the real upload size in the backend and worker (004, 021).
3. Add real malware scanning outside the transaction (005).

### Phase 1: Small fixes with high value

1. Return the latest public messages (036).
2. Guard the public-chat load (010).
3. Move `RequireAuth` to module scope (028).
4. Keep the draft when a send fails (029).
5. Stop storing the password hash in sessions (037).
6. Upgrade React Router (016).

### Phase 2: Protect accounts and deployments

1. Add rate limits, a password policy, and session rotation (013).
2. Remove the global directory and restrict the inspector (015).
3. Automate migrations (017) and remove default credentials (018).
4. Make CI required and add scanning (019).

### Phase 3: Make realtime and media reliable

1. Make read cursors monotonic and coalesced (009).
2. Tie WebSocket lifetime to login (027).
3. Add worker retry, DLQ, Compose service, and outbox (007, 011).
4. Use durable deduplication and remove storage checks on reads (020, 025).

### Phase 4: Reduce remaining debt

1. Enforce retention, readiness, and multi-instance monitoring (024, 043, 044).
2. Remove the legacy pages and tracked build output (033).

## Suggested ownership

- **Security/platform:** DEBT-001, 008, 013-019, 032, 043-045.
- **Backend/realtime:** DEBT-004, 005, 009, 015, 025, 026, 031, 036, 037.
- **Media platform:** DEBT-004, 005, 007, 011, 012, 020-024, 042.
- **Frontend:** DEBT-009, 010, 016, 027-030, 033, 035, 038-041.
- **Product/privacy:** DEBT-015, 024, 030, 048.

## Audit limitations

This was a source-level audit, not a penetration test. No production network, cloud IAM policy, reverse proxy, TLS configuration, deployed cookie attributes, object-store bucket policy, or live database was available. Findings whose exploitability depends on those controls state that dependency; absence of those external controls must not be inferred from the repository alone.
