# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Repository layout

Monorepo with independent build units (no root build):

- `chat-app-backend/` — Spring Boot 3.5 / Java 25 chat server (REST + STOMP-over-WebSocket). Package `com.hello.chatapp`; seed data runners in `com.hello.seed` (run `UserSeeder` → `GroupSeeder` → `MessageSeeder`).
- `chat-app-frontend/` — React 19 + TypeScript (Vite, MUI). Dev server proxies to `http://localhost:9010`; `pnpm run build:spring` copies the build into `chat-app-backend/src/main/resources/static/` (so changes there are often generated, not hand-written).
- `media-processing/` — Micronaut 5 worker that consumes video-processing jobs from RabbitMQ, runs ffmpeg/ffprobe, writes renditions/posters to object storage, and calls back the backend (`InternalMediaProcessingController`, shared `MEDIA_PROCESSING_CALLBACK_TOKEN`).
- `bot-simulator/` — Spring Boot load generator (virtual-thread STOMP bots). Requires seeded users/groups.
- `e2e/` — Playwright tests (pnpm, Node ≥ 24). `gatling/` — performance tests.
- `docs/` — `records/` holds one numbered markdown file per feature/optimization/fix (`NN_NAME.md`, indexed in `records/README.md`), split into `records/tasks/` and `records/bugs/`, plus PlantUML diagrams in `records/diagram/`. These are the design records; read the relevant one before changing a feature. `features/` describes how each feature works today; `testing/` defines the test taxonomy, execution policy and traceability matrices; `notes/` holds general learning notes.

## Commands

Backend (run from `chat-app-backend/`; Make targets source `.env.local`, created from `.env.local.example` on first run):

```sh
make upd                 # infra only in Docker: Postgres(5434), Redis, RabbitMQ, RustFS, ClamAV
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

Multiple instances locally: `mvn clean package`, then `java -jar target/chat-app-0.0.1-SNAPSHOT.jar --server.port=9011 --management.server.port=9031 --spring.application.instance-id=instance-2`.

Frontend (from `chat-app-frontend/`): `pnpm install`, `pnpm dev` (:3000), `pnpm lint`, `pnpm typecheck`, `make test` (all, once), `make test.file FILE=joinLinks` (single), `make test.components`, `make test.utils`.

Media processing (from `media-processing/`): `make run` (`./mvnw mn:run`), `make test`.

Tests: unit tests use H2 (`src/test/resources/application.yaml`, `ddl-auto: create-drop`). Test naming drives Surefire/Failsafe split — see `.claude/rules/java-tests.md`.

## Architecture

System overview: `docs/architecture.md`. How each feature works: `docs/features/`. The backend runs as N stateless instances sharing Postgres, Redis (sessions) and RabbitMQ. Rules that follow from that:

- **Realtime:** publish with `RealtimeMessageDeliveryService.publish(destination, payload)`, never `convertAndSend` alone, or users on other instances miss the event.
- **Persistence:** JPA runs with `ddl-auto: validate`, so every entity change needs a new Flyway migration (`src/main/resources/db/migration/V<n>__*.sql`, optional rollback in `migration/down/U<n>__*.sql`). Timestamps are `timestamptz`/`Instant`.
- **After commit:** realtime publishes, job enqueues and object deletes go through `util/AfterCommit`; database writes there need `REQUIRES_NEW`.
- **Concurrency:** follow the existing patterns: optimistic locking on messages (`@Version`), conditional `UPDATE ... WHERE` for group latest-message, lock the group row before checking permissions in membership changes. Race fixes are indexed in `docs/records/race_condition_issues.md`.

## Rules and skills

Coding conventions live in `.claude/rules/`; Java, test and React rules are scoped by `paths:` and load when matching files are touched. Skills in `.claude/skills/`: `feature-docs`, `github-pr-list-unresolved`, `github-pr-fix-review`.

Files Claude should not read (secrets, dependencies, generated output) are listed as `permissions.deny` rules in `.claude/settings.json`.
