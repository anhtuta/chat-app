# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Repository layout

Monorepo with independent build units (no root build):

- `chat-app-backend/` — Spring Boot 3.5 / Java 25 chat server (REST + STOMP-over-WebSocket). Package `com.hello.chatapp`; seed data runners in `com.hello.seed` (run `UserSeeder` → `GroupSeeder` → `MessageSeeder`).
- `chat-app-frontend/` — React 19 + TypeScript (Create React App, MUI). Dev server proxies to `http://localhost:9010`; `npm run build:spring` copies the build into `chat-app-backend/src/main/resources/static/` (so changes there are often generated, not hand-written).
- `media-processing/` — Micronaut 5 worker that consumes video-processing jobs from RabbitMQ, runs ffmpeg/ffprobe, writes renditions/posters to object storage, and calls back the backend (`InternalMediaProcessingController`, shared `MEDIA_PROCESSING_CALLBACK_TOKEN`).
- `bot-simulator/` — Spring Boot load generator (virtual-thread STOMP bots). Requires seeded users/groups.
- `e2e/` — Playwright tests (pnpm, Node ≥ 24). `gatling/` — performance tests.
- `docs/` — `records/` holds one numbered markdown file per feature/optimization/fix (`NN_NAME.md`, indexed in `records/README.md`), split into `records/tasks/` and `records/bugs/`, plus PlantUML diagrams in `records/diagram/`. These are the design records; read the relevant one before changing a feature. `features/` describes how each feature works today; `notes/` holds general learning notes.

## Commands

Backend (run from `chat-app-backend/`; Make targets source `.env.local`, created from `.env.local.example` on first run):

```sh
make upd                 # infra only in Docker: Postgres(5434), Redis, RabbitMQ, RustFS
make db.migrate          # Flyway migrations (Flyway is disabled at app startup; run this explicitly)
make run.be              # backend on :9010
make run.local           # build FE into static/ then run backend
make start / make stop   # full Docker stack incl. 3 app instances (multi-instance profile)
make test.be.ut          # unit tests (./mvnw test, Surefire)
make test.be.it          # integration tests (Failsafe)
make test.be             # both
./mvnw test -Dtest=GroupServiceTest                          # single unit test class
./mvnw test -Dtest=GroupServiceTest#methodName               # single method
./mvnw test-compile failsafe:integration-test failsafe:verify -Dit.test=FooIntegrationTest  # single IT
make test.e2e            # Playwright against a running app on :9010
```

Multiple instances locally: `mvn clean package`, then `java -jar target/chat-app-0.0.1-SNAPSHOT.jar --server.port=9011 --spring.application.instance-id=instance-2`.

Frontend (from `chat-app-frontend/`): `npm start` (:3000), `make test` (all, once), `make test.file FILE=joinLinks` (single), `make test.components`, `make test.utils`.

Media processing (from `media-processing/`): `make run` (`./mvnw mn:run`), `make test`.

Tests: unit tests use H2 (`src/test/resources/application.yaml`, `ddl-auto: create-drop`). Test naming drives Surefire/Failsafe split — see `.claude/rules/java-tests.md`.

## Architecture

**Multi-instance realtime delivery (the core design).** The backend runs as N stateless instances behind shared Postgres/Redis/RabbitMQ. Each instance uses Spring's in-memory `SimpleBroker` (`/topic`, `/user`; app prefix `/app`; endpoint `/ws`) for its own WebSocket clients, and RabbitMQ to fan out across instances:

- `RealtimeMessageDeliveryService.publish(destination, payload)` sends to the local broker **and** publishes to RabbitMQ via `CustomRabbitMQBrokerHandler`. Always use it rather than calling `convertAndSend` alone, or users on other instances miss the event.
- RabbitMQ topology: fixed topic exchanges (`chat.public`, `chat.groups`, `chat.user-updates`) and one inbound queue per instance; bindings are added/removed dynamically as local STOMP subscriptions appear/disappear (`RabbitMQSubscriptionInterceptor`, `DynamicRabbitMQListener`). Listeners skip messages that originated from their own instance and forward the rest into the local broker. History and rationale: `docs/records/tasks/10_RABBITMQ_TOPOLOGY_OPTIMIZATION.md`, `docs/records/bugs/22_...`.
- Per-user sidebar updates (`/topic/user.<name>.group-updates`) are produced by `GroupSummaryUpdatePublisher`; subscription access is checked in `WebSocketSecurityChannelInterceptor` / `GroupTopicAccessRevocationInterceptor`.

**Auth/session.** Spring Security with Spring Session stored in Redis (cookie `CHATAPP_SESSION`), shared across instances; the WebSocket handshake reuses that session (`WebSocketHandshakeInterceptor`). See `docs/records/tasks/16_AUTH_FLOW.md`, `docs/records/tasks/18_...`.

**Persistence.** Postgres with Flyway migrations in `src/main/resources/db/migration` (`V<n>__*.sql`, with optional rollback scripts in `migration/down/U<n>__*.sql`). JPA runs with `ddl-auto: validate`, so every entity change needs a new migration. Timestamps are `timestamptz`/`Instant` (`docs/records/tasks/20_...`).

**Media.** Clients upload directly to S3-compatible storage (RustFS locally; providers in `storage/` behind `ObjectStorageProvider`) using presigned single-part or multipart URLs managed by `MediaUploadSessionService`. Video messages are enqueued to RabbitMQ (`RabbitMediaProcessingService`) **after commit**, processed by `media-processing`, and results applied through the internal callback, then republished realtime. See `docs/records/tasks/12_...`, `docs/records/tasks/29_...`, `docs/records/bugs/31_`–`35_`, `docs/records/tasks/43_...`.

**Concurrency is a recurring theme.** Many docs (`19`, `21`, `23`, `24`, `31`–`35`, `41`) record race fixes: optimistic locking on messages (`@Version`), conditional `UPDATE ... WHERE` for group latest-message, lock ordering for membership mutations, after-commit side effects via `util/AfterCommit`. Follow the same patterns.

## Rules and skills

Coding conventions live in `.claude/rules/`; Java, test and React rules are scoped by `paths:` and load when matching files are touched. Skills in `.claude/skills/`: `feature-docs`, `github-pr-list-unresolved`, `github-pr-fix-review`.

Files Claude should not read (secrets, dependencies, generated output) are listed as `permissions.deny` rules in `.claude/settings.json`.
