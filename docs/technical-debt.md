# Technical Debt, Security, and Architecture Audit

Audit date: 2026-09-07  
Scope: `chat-app-backend`, `chat-app-frontend`, `media-processing`, `bot-simulator`, `e2e`, deployment configuration, database migrations, tests, and architecture documentation.  
Method: static source/configuration review, dependency audit, and local test execution against the current working tree (including uncommitted media-processing work).

## Executive summary

The repository has a reasonably well-tested chat domain and unusually detailed design documentation, but it is not production-ready. The highest risks are trust-boundary failures around operational endpoints, WebSockets, and media uploads; an unfinished media-service split; and missing release/deployment controls.

Immediate release blockers:

1. Non-health Actuator endpoints are unauthenticated.
2. Clients can emit messages that impersonate system notices.
3. Private group messages can continue reaching kicked or banned WebSocket subscribers.
4. Media completion trusts the client-declared size and malware scanning always succeeds.
5. The media worker's unauthenticated local trigger is enabled in default configuration.
6. Worker failures are acknowledged without retry or a durable failure result to the backend.

The strongest positive controls found were server-side group authorization, hashed join tokens at rest, post-commit realtime publishing in newer flows, optimistic locking for moderation, argument-list subprocess invocation instead of shell execution, and useful concurrency-focused backend tests.

## Priority definitions

- **P0 — Critical:** credible confidentiality, integrity, availability, or release-blocking exposure. Fix before production access.
- **P1 — High:** likely security/reliability incident or major scale/deployment failure. Schedule immediately after P0.
- **P2 — Medium:** material correctness, operability, maintainability, or performance debt.
- **P3 — Low:** hardening, cleanup, and smaller consistency gaps.

## P0 — Critical

### DEBT-001: Non-health Actuator endpoints are publicly accessible

**Evidence**

- `chat-app-backend/src/main/java/com/hello/chatapp/config/SecurityConfig.java:44-59` permits health explicitly, protects only `/api/**` and `/ws/**`, then uses `anyRequest().permitAll()`.
- `chat-app-backend/src/main/resources/application.yaml:49-53` exposes `metrics`, `prometheus`, `threaddump`, and `metrics-tags`.

**Impact**

Unauthenticated callers can obtain JVM/thread state, internal metrics, route behavior, and operational metadata. Thread-dump endpoints can also be expensive enough to aid denial of service.

**Remediation**

Expose only health publicly. Put management endpoints on an internal port/network and require an administrative identity for everything under `/actuator/**`.

**Acceptance criteria**

- Anonymous requests to Prometheus, metrics, and thread-dump endpoints return 401/403 or are unreachable.
- Security integration tests cover each exposed management endpoint.

### DEBT-002: A client can spoof system messages

**Evidence**

- `chat-app-backend/src/main/java/com/hello/chatapp/controller/WebSocketController.java:60-68,90-94,111-113` treats any client content starting with `[SYSTEM] ` as a non-persisted system-like message and publishes it.
- Real system events use `MessageType.SYSTEM` and `SystemEventType`, creating two incompatible trust models.

**Impact**

Any authenticated user can send authoritative-looking notices such as bans, password-reset instructions, or administrator announcements.

**Remediation**

Remove the client-controlled prefix branch. Only server-side domain services should create system events. Treat all client payloads as user messages.

**Acceptance criteria**

- Sending `[SYSTEM] ...` cannot create a system-styled or privileged message.
- A regression test covers public and group destinations.

### DEBT-003: Kicked or banned users can retain private group WebSocket access

**Evidence**

- `chat-app-backend/src/main/java/com/hello/chatapp/config/WebSocketConfig.java:55-71` leaves `GroupTopicAccessRevocationInterceptor` registration disabled.
- Authorization is checked on initial subscription, but the server relies on a personal update and cooperative client unsubscribe after membership removal.

**Impact**

A modified, offline, or uncooperative client can keep an existing `/topic/group.{id}` subscription and receive later private messages.

**Remediation**

Enforce revocation server-side on outbound delivery, disconnect affected subscriptions, or move private groups to user-targeted fan-out backed by cached authorization.

**Acceptance criteria**

- After kick/ban commits, an existing connection receives no subsequent group payload.
- A two-client integration test proves revocation without client cooperation.

### DEBT-004: Media size limits are bypassable at upload completion

**Evidence**

- `chat-app-backend/src/main/java/com/hello/chatapp/service/MediaUploadSessionService.java:318-325` validates only client-declared `sizeBytes`.
- `MediaUploadSessionService.java:359-371` verifies only that the object exists.
- `chat-app-backend/src/main/java/com/hello/chatapp/storage/MinioObjectStorageProvider.java:163-178` performs a stat but exposes only existence, not authoritative size.

**Impact**

An attacker can declare a small file, upload a much larger object through the presigned URL, and consume storage, bandwidth, disk, memory, and transcoding capacity beyond configured limits.

**Remediation**

Return object metadata from storage and enforce actual size against both the declaration and type-specific maximum before scan or message publication. Apply equivalent constraints to multipart completion.

**Acceptance criteria**

- Oversized and declaration-mismatched objects are rejected and removed/quarantined.
- Integration tests use real object-storage metadata.

### DEBT-005: Malware scanning is a production no-op

**Evidence**

- `chat-app-backend/src/main/java/com/hello/chatapp/service/NoOpMalwareScanService.java:10-27` is the active service and always succeeds.
- `MediaUploadSessionService.java:217-220` marks uploads complete after this no-op.

**Impact**

Malware can be distributed through signed download URLs under the application's trusted origin and storage account.

**Remediation**

Quarantine uploads until a real scanner returns a durable result. Fail closed on scanner timeout/error, and publish media only after a clean verdict.

**Acceptance criteria**

- Infected, timeout, and scanner-unavailable cases never become downloadable messages.
- Scan status is persisted and auditable.

### DEBT-006: Unauthenticated CPU/storage trigger is enabled by default

**Evidence**

- `media-processing/src/main/resources/application.properties:37-39` sets `media-processing.local-trigger.enabled=true`.
- `media-processing/src/main/java/com/hello/mediaprocessing/controller/LocalMediaProcessingTriggerController.java:21-49` exposes a blocking processing endpoint without authentication.
- The request can select a bucket and object key; the service uses storage credentials and ffmpeg.

**Impact**

Any caller reaching port 9020 can trigger costly downloads/transcodes and access any bucket permitted to the worker credentials.

**Remediation**

Default the endpoint off, compile or profile-gate it to local development, bind it to loopback, and require authentication plus a bucket allowlist whenever enabled.

**Acceptance criteria**

- Production/default startup does not register the endpoint.
- Tests cover disabled and unauthorized states.

## P1 — High

### DEBT-007: Worker failures are ACKed and never reach the backend

**Evidence**

- `media-processing/src/main/java/com/hello/mediaprocessing/service/MediaProcessingJobHandler.java:188-200` catches processing failures and returns `PROCESSING_FAILED`.
- `media-processing/src/main/java/com/hello/mediaprocessing/messaging/MediaProcessingJobConsumer.java:29-32` ignores the return value and returns normally, which normally acknowledges delivery.
- `LoggingMediaProcessingResultSink` only logs successful/partial results; failure paths do not call the sink.
- `max-retries` is configured but unused.

**Impact**

A failed transcode disappears from the queue while the backend can remain `PROCESSING_PENDING` indefinitely. Operators get only logs, with no retry, dead-letter record, or user-visible terminal state.

**Remediation**

Define explicit ACK/NACK/DLQ semantics, wire bounded retries, and emit a versioned result for every terminal state. Persist or callback failures to the backend.

**Acceptance criteria**

- Transient failures retry up to the configured limit.
- Permanent failures enter a DLQ and update media state to failed.
- Consumer integration tests assert queue behavior.

### DEBT-008: Cookie-authenticated APIs broadly opt out of CSRF protection

**Evidence**

- `chat-app-backend/src/main/java/com/hello/chatapp/config/SecurityConfig.java:41-43` ignores CSRF for all `/api/**` and `/ws/**`.
- The SPA authenticates with a session cookie and `credentials: "include"`.
- Cookie `SameSite`, `Secure`, and `HttpOnly` policy is not explicitly set in `application.yaml`.

**Impact**

Security depends on browser cookie defaults and deployment topology. Same-site subdomains, future `SameSite=None` configuration, or a compromised allowed origin can perform authenticated mutations.

**Remediation**

Use Spring's SPA CSRF token pattern for mutating requests and explicitly configure cookie attributes. If moving to bearer tokens, document and enforce that trust model consistently.

**Acceptance criteria**

- Mutating APIs reject missing/invalid CSRF tokens.
- Cross-origin and same-site hostile-origin tests exist.

### DEBT-009: Read cursors can regress and create a write storm

**Evidence**

- `chat-app-frontend/src/pages/ChatPage.tsx:170-201` sends an acknowledgement whenever the observed tail changes, allows overlapping requests, and records whichever response finishes last.
- `chat-app-backend/src/main/java/com/hello/chatapp/service/GroupService.java:214-224` load-saves the incoming cursor without a monotonic condition.
- `docs/records/tasks/41_READ_CURSOR_WRITE_SCALING.md:9-38` already documents the race and a 20,000 requests/second upper-bound example.

**Impact**

Out-of-order requests move read state backward, unread badges reappear, and busy groups generate excessive HTTP, database, index, and WAL load.

**Remediation**

Implement a monotonic database update and fixed-interval client coalescing with at most one in-flight request per group.

**Acceptance criteria**

- An older cursor can never overwrite a newer cursor across tabs/devices.
- Concurrency and sustained-message load tests cover the path.

### DEBT-010: Stale chat loads can overwrite the active conversation

**Evidence**

- `chat-app-frontend/src/pages/ChatPage.tsx:267-356` starts asynchronous loads on chat switches without cancellation or a request-generation check.
- Successful responses unconditionally call `setMessages`.

**Impact**

Rapid navigation can display one group's messages under another group's header and corrupt the pagination cursor for the active chat.

**Remediation**

Use `AbortController` or a generation ID and check the active chat before every state update.

**Acceptance criteria**

- A delayed response from a previous chat cannot mutate current message/loading/pagination state.
- A deterministic race test covers A → B switching.

### DEBT-011: The media service boundary is not connected end to end

**Evidence**

- Phase 7 now has a backend RabbitMQ publisher, worker result callback, canonical-row update, and MinIO original cleanup.
- `media-processing.worker.enabled=false`; the worker is absent from Compose.
- RabbitMQ publication is after commit but has no transactional outbox, so a crash between commit and publish can still lose work.

**Impact**

The deployed Compose system does not start the worker automatically, and RabbitMQ-only handoff can still lose work in the post-commit publish gap.

**Remediation**

Add the worker to Compose and implement the Phase 13 durable job/outbox handoff.

**Acceptance criteria**

- A Compose integration test uploads a video and reaches `MEDIA_READY` or `PROCESSING_FAILED`.
- Delivery is idempotent across retries.

### DEBT-012: Cross-service contracts and derived object keys have drifted

**Evidence**

- Phase 7 removed the backend placeholder key derivation; the worker is now the only side that derives `.transcoded.mp4` keys.
- Message and processing enums are duplicated between modules, with no shared schema or compatibility tests.

**Impact**

After connecting the worker, backend URLs can remain null or point at the wrong object; enum/JSON changes can silently break consumers.

**Remediation**

Create a versioned contracts module or JSON Schema/OpenAPI contract, including key derivation and compatibility rules.

**Acceptance criteria**

- Producer/consumer serialization and golden key tests run in both builds.

### DEBT-013: Authentication and abuse controls are incomplete

**Evidence**

- `UserRequest.java` requires only non-blank username/password.
- `AuthService.java` has no login throttling, lockout, registration throttling, or password-strength policy.
- `AuthController.java:125-141` manually installs authentication without explicitly rotating the session ID.
- Message sends and expensive upload preparation have no per-user limits.

**Impact**

Credential stuffing, account spam, message floods, resource exhaustion, and possible session-fixation exposure are not systematically controlled.

**Remediation**

Add Redis-backed rate limits, a password policy, session-ID rotation on login, and quotas for messaging/uploads. Keep error messages non-enumerating.

**Acceptance criteria**

- Limits return 429 with retry metadata.
- Login rotates the session identifier.
- Abuse controls work across multiple backend instances.

### DEBT-014: WebSocket origin policy conflicts with HTTP CORS

**Evidence**

- `chat-app-backend/src/main/java/com/hello/chatapp/config/WebSocketConfig.java:80-85` allows all origin patterns.
- `CorsConfig.java:15-24` allows only two localhost origins and credentials.

**Impact**

Cookie-bearing cross-origin WebSocket handshakes may be accepted under deployment-specific cookie/proxy settings.

**Remediation**

Use one environment-driven origin allowlist for HTTP and WebSocket handshakes; reject unknown origins before upgrade.

**Acceptance criteria**

- A disallowed-origin handshake fails.
- Wildcard credentialed origins cannot be enabled in production.

### DEBT-015: Authenticated users can enumerate users and live WebSocket topology

**Evidence**

- `GroupController.java:51-58` returns `userRepository.findAll()` through `/api/groups/users`.
- `WebSocketInspectorController.java:17-108` exposes usernames, session IDs, destinations, subscription IDs, and counts to any authenticated user.

**Impact**

This leaks the full user directory, online presence, private group identifiers, and connection topology for reconnaissance and privacy abuse.

**Remediation**

Remove the global directory in favor of scoped search. Restrict the inspector to a disabled-by-default dev/admin profile.

**Acceptance criteria**

- Ordinary users cannot retrieve global user or connection inventories.

### DEBT-016: Frontend runtime and build dependencies contain known vulnerabilities

**Evidence**

- `npm audit --omit=dev` against `chat-app-frontend/package-lock.json` reported 59 advisories: 2 critical, 31 high, 14 moderate, and 12 low.
- Runtime-relevant `@remix-run/router` is locked at 1.23.1 (`package-lock.json:3469-3476`) and is affected by published open-redirect/XSS advisories.
- Critical transitive findings include `shell-quote@1.8.3` and `websocket-driver@0.7.4`; many are inherited from the obsolete `react-scripts@5.0.1` build chain and require exposure analysis rather than assuming browser exploitability.

**Impact**

There is a confirmed vulnerable runtime router plus a large unsupported build/development attack surface.

**Remediation**

Upgrade React Router immediately. Migrate away from Create React App, then rerun audit and document accepted build-only residuals.

**Acceptance criteria**

- No critical/high runtime advisories.
- CI runs dependency scanning and fails on newly introduced severe runtime issues.

### DEBT-017: Default deployment cannot initialize an empty database

**Evidence**

- `application.yaml:16-22` combines `ddl-auto: validate` with `flyway.enabled: false`.
- Compose has no migration job and repeats schema validation for app instances.

**Impact**

A fresh deployment fails until a manual, undocumented-in-runtime migration step occurs. Rolling deployments can start mixed schema/application versions.

**Remediation**

Choose one canonical migration owner: a deployment init job or one controlled application migrator. Keep application instances on validation after migration.

**Acceptance criteria**

- A clean-volume deployment boots without manual intervention.
- Migration compatibility is tested before rollout.

### DEBT-018: Known default credentials and publicly bound infrastructure ports

**Evidence**

- `application.yaml`, `media-processing/application.properties`, `bot-simulator/application.yaml`, and `docker-compose.yml` contain defaults such as `5555`, `redis123`, `guest`, `minioadmin`, and `admin`.
- Compose publishes PostgreSQL, Redis, RabbitMQ management, MinIO, Prometheus, and Grafana ports to the host.

**Impact**

Copying local configuration to a reachable environment yields trivial compromise of data, sessions, queues, objects, and monitoring.

**Remediation**

Require secrets outside a clearly named local profile, use secret mounts/managers, bind local ports to loopback, and keep infrastructure on private networks.

**Acceptance criteria**

- Production configuration fails fast when secrets are absent or equal known defaults.
- Infrastructure is not internet-addressable.

### DEBT-019: No CI/CD or repository-wide release gate

**Evidence**

- No workflow runs backend unit/integration tests, frontend tests/build, worker tests, E2E, dependency scanning, container scanning, or migration smoke tests.
- Modules are independent builds with no root orchestrator.

**Impact**

Contract drift, security regressions, broken fresh deployments, and module-specific test failures can merge undetected.

**Remediation**

Add a matrix pipeline and a root verification entrypoint. Separate fast tests from service-backed integration/E2E stages.

**Acceptance criteria**

- Protected branches require all module builds, backend `verify`, worker tests, frontend tests/build, contract tests, and security scans.

## P2 — Medium

### DEBT-020: Media worker deduplication is single-node and unbounded

**Evidence**

- `InMemoryMediaProcessingJobDeduplicationStore.java:11-61` stores job IDs in a JVM `ConcurrentHashMap`.
- Completed entries are never evicted.

**Impact**

Multiple worker instances can process the same media concurrently, while a long-lived instance leaks one map entry per completed job.

**Remediation**

Use a durable lease/idempotency record keyed by stable media operation, with expiry and completion retention.

### DEBT-021: Worker source downloads have no authoritative size limit

**Evidence**

- `MinioObjectStorageDownloader.java:61-80` calls `statObject` but does not check `stat.size()` before copying the full stream to disk.

**Impact**

Oversized or malicious objects can fill worker disk and monopolize processing resources.

**Remediation**

Reject above a configured source limit before download, enforce a streaming byte cap, and monitor workspace usage.

### DEBT-022: Worker configuration advertises controls that do nothing

**Evidence**

- `MediaProcessingWorkerProperties.java:30-34` defines `consumerConcurrency` and `maxRetries`.
- No production code reads either property.
- Handoff enum values beyond RabbitMQ have no implementation.

**Impact**

Operators can believe throughput and retry policy changed when runtime behavior is unchanged.

**Remediation**

Wire and test each setting or remove unsupported configuration until implemented.

### DEBT-023: Subprocess lifecycle and output capture are insufficiently bounded

**Evidence**

- `FfmpegVideoTranscoder.java:54-95` and `FfprobeVideoMetadataExtractor` use background readers with `readAllBytes()`.
- Interrupt paths do not consistently destroy the child process.
- `CompletableFuture.supplyAsync` uses the common pool.

**Impact**

Adversarial media can create large diagnostic strings; cancellation can leave orphan processes; concurrent jobs contend with unrelated common-pool work.

**Remediation**

Cap captured output, use a dedicated bounded executor, and destroy/wait for subprocesses in all timeout/interruption/error paths.

### DEBT-024: Media retention is configuration-only

**Evidence**

- `chat.media.retention-days` is returned to clients through `PrepareMediaMessageResponse`.
- No scheduled cleanup or object-store lifecycle integration references the property.

**Impact**

Storage grows indefinitely while users/operators are told a retention period exists.

**Remediation**

Implement object lifecycle rules plus database tombstoning/reconciliation and report cleanup failures.

### DEBT-025: Message mapping performs synchronous object-store HEAD requests

**Evidence**

- `MessageResponseMapper.java:86-104` calls `objectExists` for thumbnail, preview, and transcoded keys while mapping each attachment.

**Impact**

History reads and realtime fan-out can multiply into several storage network calls per attachment, increasing latency and MinIO load.

**Remediation**

Persist authoritative derivative readiness and avoid existence checks on the read hot path.

### DEBT-026: WebSocket/backend publish failures are swallowed

**Evidence**

- `CustomRabbitMQBrokerHandler.java:179-194` logs RabbitMQ publish exceptions and returns success to its caller.
- Dynamic listener exceptions are similarly logged without a retry/dead-letter strategy.

**Impact**

Remote instances silently miss messages while the originating request appears successful.

**Remediation**

Add confirms, retry/outbox semantics where durability is required, delivery-failure metrics, and alerts.

### DEBT-027: Frontend WebSocket lifecycle is not tied to authentication lifecycle

**Evidence**

- `WebSocketProvider.tsx:155-181` removes only the personal subscription when `username` becomes null.
- `disconnectWebSocket()` runs only when the provider unmounts; the provider remains mounted across logout.

**Impact**

A stale STOMP connection and group subscription can persist after logout until server/session cleanup or page unload.

**Remediation**

Disconnect and clear all refs on logout; create a fresh connection after reauthentication.

### DEBT-028: Theme changes can remount the full authenticated chat tree

**Evidence**

- `chat-app-frontend/src/App.tsx:110-117` defines `RequireAuth` inside `AppRoutes`.
- Theme state updates re-render `AppRoutes`, creating a new component type.

**Impact**

Theme changes can drop loaded messages, subscriptions, pagination, and pending UI state.

**Remediation**

Move route guards to module scope and add a state-preservation test.

### DEBT-029: Disconnected message sends fail silently

**Evidence**

- `ChatPage.tsx:370-379` returns when disconnected.
- The composer is not disabled and receives no actionable failure.

**Impact**

Users can lose drafted/sent messages during reconnect windows without knowing.

**Remediation**

Keep the draft, disable or label send while disconnected, and surface retryable failure state.

### DEBT-030: Join secrets are placed in URLs

**Evidence**

- Frontend route `/join/:token` and backend route `/api/groups/join-links/{token}/join` put the raw token in paths.
- Login redirects can nest the token in a query parameter.

**Impact**

Tokens can leak through browser history, access/proxy/analytics logs, copied screenshots, and referrers.

**Remediation**

Exchange the landing token once, remove it from the URL with `replaceState`, and submit it in a request body.

### DEBT-031: WebSocket payload validation and error delivery are incomplete

**Evidence**

- `MessageRequest.java` has no bean-validation constraints or maximum length.
- WebSocket handler parameters do not use validated payload semantics.
- `GlobalExceptionHandler.java:115-122` logs WebSocket authorization errors but does not send a client error frame.

**Impact**

Oversized/blank payloads reach persistence and can produce opaque server errors; clients cannot distinguish rejection from message loss.

**Remediation**

Define validated DTO constraints, STOMP size limits, per-user rate limits, and a stable user-error destination.

### DEBT-032: Default logs expose excessive application data

**Evidence**

- `application.yaml:18,73-75` enables SQL and application DEBUG logging by default.
- `WebSocketSecurityChannelInterceptor.java:63` logs full inbound payloads.
- `chat-app-frontend/src/services/websocket.ts:52-57,107-111` logs STOMP frames and received message objects.
- `EarlyPropertyPrinter.java:20-29` logs storage access-key identity and connection details.

**Impact**

Chat content, usernames, query details, topology, and storage identity can enter server logs, browser consoles, or session-recording products.

**Remediation**

Make production defaults INFO with SQL/frame-body logging off and redact all credential identifiers.

### DEBT-033: Frontend deployment has divergent and stale paths

**Evidence**

- `package.json` copies builds to `../chat-app-backend/src/main/resources/static/`.
- `chat-app-frontend/copy-to-spring.sh:6-8` targets `../src/main/resources/static`, which is incorrect from the frontend directory.
- Backend static resources include legacy authentication pages and committed generated SPA output.

**Impact**

Different release commands produce different artifacts or update the wrong directory; stale bundles and dual auth UIs remain deployable.

**Remediation**

Use one reproducible build pipeline, remove generated output from source control where practical, and retire legacy pages.

### DEBT-034: Frontend toolchain and type safety are beyond their support horizon

**Evidence**

- React 19.2 is combined with `react-scripts@5.0.1` and TypeScript 4.9.
- `tsconfig.json:3-9` enables `allowJs`, `skipLibCheck`, and `strict: false`.

**Impact**

The project inherits old webpack/dev-server dependencies and suppresses nullability/type errors in complex asynchronous code.

**Remediation**

Migrate to a maintained bundler and enable strict TypeScript incrementally by directory.

### DEBT-035: Test coverage misses the highest-risk integration paths

**Evidence**

- Frontend has 10 test files, mostly utilities; `ChatPage`, API, WebSocket provider, multipart uploads, and moderation flows lack direct tests.
- Media worker has no RabbitMQ consumer, MinIO integration, local-trigger security, or real subprocess lifecycle tests.
- Bot simulator has no test sources.
- E2E has only basic login/chat coverage and is not automated.

**Impact**

The exact races and trust-boundary failures listed above are easy to reintroduce.

**Remediation**

Prioritize tests by incident risk: auth/security boundaries, chat-switch races, queue ACK/DLQ behavior, upload size/scan enforcement, and multi-instance revocation.

## P3 — Low

### DEBT-036: Public message history is capped and not cursor-paginated

`MessageRepository.java:20-22` contains a TODO and a hard limit of 100. Busy public rooms cannot retrieve complete history, and the JPQL `LIMIT` usage is provider-specific.

### DEBT-037: The global `User` entity is stored in long-lived sessions

`AuthController.java:140-141` and `WebSocketHandshakeInterceptor.java:35-40` store/copy the entity. Store only immutable identity claims and reload current user state as needed.

### DEBT-038: Frontend API error handling is inconsistent

Some API methods use `handleErrorResponse`, others parse JSON regardless of status, and 401 handling performs `window.location.href = "/login"`. Centralize typed errors and route-aware reauthentication.

### DEBT-039: No frontend error boundary exists

An uncaught render error can blank the whole SPA. Add route-level boundaries with recovery and telemetry.

### DEBT-040: Long message lists are not virtualized

All loaded messages remain in the DOM while group pagination uses a small page size. Add virtualization before large-history usage.

### DEBT-041: Group-detail fetches can overwrite a user's draft edits

`GroupDetailsDialog` seeds form state when its request completes without protecting fields already edited during the request.

### DEBT-042: Last local media result is process-global

`LastMediaProcessingResultHolder` stores one atomic last result. Concurrent local-trigger requests can overwrite each other's response lookup. Return the handler result directly or store by job ID with expiry.

### DEBT-043: Health checks are liveness-only

Backend and worker health endpoints do not verify database, Redis, RabbitMQ, storage, or disk readiness. Split liveness from readiness and keep dependency checks bounded.

### DEBT-044: Monitoring does not represent multi-instance topology

Prometheus is configured around a host target and does not reliably scrape all optional backend instances or the media worker. Generate service-network targets and alert on missing instances.

### DEBT-045: Container images are not reproducibly pinned

Compose uses `latest` for MinIO, Prometheus, and Grafana. Pin immutable versions or digests and automate controlled updates.

### DEBT-046: Repository ignore and local-data hygiene are fragile

The root `.gitignore` omits common Node output, environment files, and Docker bind-mounted data. Local broker/database/object data lives under the repository tree, increasing accidental commit and tooling-cost risk.

### DEBT-047: Architecture documentation contains stale operational instructions

Examples include obsolete Make targets, old Compose service names, and documents that describe the desired media pipeline more completely than the runtime implementation. Add “implemented / planned” status to each feature document and validate commands in CI.

### DEBT-048: Product/privacy policies are implicit

Users can be added to groups without consent, all authenticated users can currently search the global directory, and retention/archival semantics are not enforced uniformly. Document product policy and encode it in authorization and data-lifecycle tests.

## Architectural inconsistencies to resolve

### System-event ownership

Server-owned `MessageType.SYSTEM` events coexist with client-controlled `[SYSTEM]` strings. The server-owned model should be the only model.

### Media-processing ownership

Backend `@Async` placeholders coexist with a disabled, disconnected Micronaut worker. Pick one production owner and one durable state machine.

### Realtime authorization

Subscription-time authorization is strong, but post-membership-change delivery relies on client behavior. Authorization must remain server-enforced for the lifetime of the subscription.

### API security posture

HTTP CORS is allowlisted, WebSocket origins are wildcarded, CSRF is bypassed, and cookie hardening is implicit. These controls need one documented browser threat model.

### Deployment ownership

Migrations exist but do not run in the default deployment. Static builds have multiple copy mechanisms. Monitoring describes multi-instance operation but does not observe it.

### Documentation versus executable behavior

Design documents are often ahead of implementation. Treat diagrams and future phases as proposals unless a test proves the deployed path.

## Verification performed

- Frontend Jest: **72 tests passed, 10 suites passed**.
- Bot simulator Maven build: **passed, but no tests exist**.
- Backend Maven unit suite: **142 discovered; 30 ran and 112 errored before execution** because Mockito's inline mock maker could not self-attach on JDK 25 in the execution environment. This is a test-harness portability issue, not evidence that 112 product behaviors failed.
- Media-processing Maven suite: **39 functional tests passed; one health-controller test was blocked by the sandbox's localhost socket restriction**.
- Frontend dependency audit: **59 advisories** (2 critical, 31 high, 14 moderate, 12 low). Build-tool advisories were not automatically classified as browser-exploitable.
- Service-backed Playwright tests were not run because the audit did not start or mutate external infrastructure.

## Recommended remediation sequence

### Phase 0: Contain exposed trust boundaries

1. Lock down Actuator.
2. Disable and secure the local media trigger.
3. Remove client system-message spoofing.
4. Enforce outbound group revocation.
5. Enforce authoritative upload size and real malware scanning.

### Phase 1: Make failures explicit and deployments reproducible

1. Define worker retry/DLQ/result behavior.
2. Enable a canonical migration step.
3. Remove default credentials and pin images.
4. Add CI and dependency/security gates.

### Phase 2: Restore correctness under concurrency

1. Make read cursors monotonic and coalesced.
2. Cancel/guard stale frontend loads.
3. Tie WebSocket lifetime to auth state.
4. Add integration tests for these races.

### Phase 3: Complete the service architecture

1. Version the media job/result contract.
2. Connect backend, broker, worker, and callback.
3. Replace in-memory dedup with durable leases.
4. Remove backend placeholders and hot-path object-store probes.

### Phase 4: Reduce maintenance and scale debt

1. Migrate from Create React App and enable strict TypeScript.
2. Enforce retention, readiness, and multi-instance monitoring.
3. Consolidate static deployment and refresh operational docs.

## Suggested ownership

- **Security/platform:** DEBT-001, 006, 008, 013-019, 032, 043-047.
- **Backend/realtime:** DEBT-002-005, 009, 015, 025-026, 031, 036-037.
- **Media platform:** DEBT-004-007, 011-012, 020-024, 042.
- **Frontend:** DEBT-009-010, 016, 027-030, 033-035, 038-041.
- **Product/privacy:** DEBT-015, 024, 030, 048.

## Audit limitations

This was a source-level audit, not a penetration test. No production network, cloud IAM policy, reverse proxy, TLS configuration, deployed cookie attributes, object-store bucket policy, or live database was available. Findings whose exploitability depends on those controls state that dependency; absence of those external controls must not be inferred from the repository alone.
