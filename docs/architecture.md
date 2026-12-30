# Architecture

A chat app with a public room and private groups, built to run as several identical backend instances. This page shows the parts of the system and how a request moves through them. How each feature works is in [features/](./features/README.md).

## Components

```mermaid
flowchart LR
    Browser["Browser<br/>React SPA"]

    subgraph Backend["chat-app-backend (N instances)"]
        I1["Instance 1<br/>REST + STOMP"]
        I2["Instance 2<br/>REST + STOMP"]
    end

    PG[("PostgreSQL<br/>users, groups, messages")]
    Redis[("Redis<br/>sessions, online counts")]
    MQ{{"RabbitMQ<br/>realtime fan-out,<br/>video jobs"}}
    S3[("Object storage<br/>photos, videos, files")]
    Worker["media-processing<br/>(ffmpeg worker)"]

    Browser -- "REST /api, WebSocket /ws" --> I1
    Browser -- "REST /api, WebSocket /ws" --> I2
    Browser -- "presigned upload / download" --> S3
    I1 & I2 --> PG
    I1 & I2 --> Redis
    I1 & I2 <--> MQ
    I1 & I2 -- "presign, verify, delete" --> S3
    MQ -- "video job" --> Worker
    Worker -- "read original, write renditions" --> S3
    Worker -- "result callback" --> I1
```

| Component | Role | Stack |
|-----------|------|-------|
| Frontend (`chat-app-frontend/`) | Single-page app. `pnpm run build:spring` copies the build into the backend's `static/` folder, and the backend serves it | React 19, TypeScript, Base UI, Tailwind CSS |
| Backend (`chat-app-backend/`) | REST API, STOMP over WebSocket, business rules | Spring Boot 3.5, Java 25 |
| PostgreSQL | Source of truth: users, groups, members, messages, media metadata | Flyway migrations, JPA |
| Redis | HTTP sessions (Spring Session) and per-user counts of open sidebar subscriptions | |
| RabbitMQ | Passes realtime events between instances; queues video-processing jobs. See [RabbitMQ topology](./rabbitmq-topology.md) | |
| Object storage | Media bytes. S3 API behind `ObjectStorageProvider` | RustFS locally, Cloudflare R2 chosen for production |
| ClamAV | Scans every upload before its message is saved. Without it, media messages are refused | |
| Media worker (`media-processing/`) | Transcodes videos, makes posters and photo thumbnails/previews, reports back to the backend | Micronaut 5, ffmpeg |

## Why instances can be added freely

The backend instances keep no state of their own that another instance needs:

- **Login** is a session in Redis, so any instance accepts any user's cookie.
- **Data** is in PostgreSQL. Concurrent writes from different instances are made safe in the database itself, with conditional updates, row locks and optimistic versioning, not with in-memory locks.
- **Realtime events** reach users on other instances through RabbitMQ.

The only per-instance state is the open WebSocket connections and their subscriptions.

## Main flows

**REST request.** The browser sends the `CHATAPP_SESSION` cookie, Spring Security loads the session from Redis, and the controller works with PostgreSQL. See [authentication](./features/authentication.md).

**Realtime message.** The browser keeps one WebSocket open to one instance. A message sent there is saved, then delivered to that instance's own subscribers and published to RabbitMQ. Every other instance with subscribers for that chat receives it and passes it to its clients. Each instance's RabbitMQ bindings follow its live subscriptions, so it only receives chats someone on it is watching. See [realtime delivery](./features/realtime-delivery.md).

**Media upload.** The backend hands out presigned URLs, the browser uploads straight to object storage, and the backend then verifies and saves the message. Videos are queued to the worker after the database commit; the worker writes playable versions and calls the backend back, which updates the message and republishes it. See [media messages](./features/media-messages.md).

## Design patterns used throughout

- **Side effects after commit.** Realtime publishes, job enqueues and object deletes run only after the database transaction commits (`util/AfterCommit`), so nobody is told about data that was rolled back. Database writes in that phase need a new transaction ([45](./records/bugs/45_AFTER_COMMIT_DATABASE_WRITES.md)).
- **Lock, then check permissions.** Membership changes lock the group row before checking the actor's role, so a permission cannot be lost between the check and the write ([24](./records/bugs/24_MEMBERSHIP_MUTATION_AUTH_LOCK_ORDER.md)).
- **Conditional updates instead of locks** where possible, for example the group's latest message ([05](./records/tasks/05_GROUP_LATEST_MESSAGE_UPDATE_STRATEGY.md)).
- **Optimistic locking** on messages (`@Version`), so concurrent edits fail with 409 instead of overwriting each other ([19](./records/bugs/19_MESSAGE_MODERATION_OPTIMISTIC_LOCKING.md)).
- **UTC everywhere.** Timestamps are `timestamptz` in the database and `Instant` in Java ([20](./records/tasks/20_UTC_DATETIME_AND_INSTANT_MIGRATION.md)).

The concurrency fixes are listed in [race_condition_issues.md](./records/race_condition_issues.md).

## Running it

| Setup | How | Notes |
|-------|-----|-------|
| Local, one instance | `make upd` (infrastructure in Docker), then `make run.be` from `chat-app-backend/` | Backend on `:9010`; frontend dev server on `:3000` (`pnpm dev`) proxies to it |
| Local, three instances | `make start` (Docker profile `multi-instance`) | Instances on `:9010`, `:9011`, `:9012`. No load balancer: each port is a separate entry point |
| Media worker | `make run` from `media-processing/` | Needs `MEDIA_PROCESSING_ENABLED=true` on the backend, otherwise videos stay "processing" |
| Monitoring | Prometheus `:9090`, Grafana `:3010` in the same Compose file | Prometheus scrapes Actuator on the loopback-only management port `:9030`. See [04](./records/tasks/04_MONITORING.md) |
| Production | Self-hosted servers in Asia, with users mainly in Southeast Asia | Migration to Cloudflare R2 storage in progress ([43](./records/tasks/43_OBJECT_STORAGE_REPLACEMENT.md)) |

Load and end-to-end testing: `bot-simulator/` simulates many chat users ([08](./records/tasks/08_BOT_SIMULATOR.md)), and `e2e/` holds Playwright tests ([09](./records/tasks/09_E2E_PLAYWRIGHT.md)).
