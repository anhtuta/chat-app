# Gatling Performance Tests

This is a standalone Gatling project for `chat-app`.

It lives at the repository root as `gatling/` so performance tests stay
separate from the deployable backend service. That keeps load-generator
dependencies, reports, feeders, and future scenarios isolated from
`chat-app-backend`.

## Current scope

Phases 1 to 3 of the
[plan record](../docs/records/tasks/44_GATLING_PERFORMANCE_TESTING_PLAN.md):

| Simulation | Purpose |
| --- | --- |
| `ChatAppHttpSmokeSimulation` | Tests the test suite: one pass through login, session check, groups and history |
| `ChatAppHttpBaselineSimulation` | Baseline and load profiles: bootstrap users, history readers and mixed REST users at a steady arrival rate |
| `ChatAppStompPocSimulation` | SockJS/STOMP proof of concept: connect, subscribe, one correlated send/receive, disconnect |

Connection-capacity and messaging load profiles are not implemented yet.

## Folder shape

```text
gatling/
├── pom.xml
├── README.md
└── src/test/
    ├── java/com/hello/chatapp/performance/
    │   ├── config/
    │   ├── protocol/
    │   ├── scenario/
    │   └── simulation/
    └── resources/
        └── feeders/
```

## What the smoke test does

The initial simulation is intentionally small and easy to read:

1. log in through `/api/auth/login`
2. verify the session with `/api/auth/check`
3. load `/api/groups`
4. load the latest history page of a random group that has messages from
   `/api/messages/groups/{groupId}`

This is enough to demonstrate:

- project structure;
- HTTP request definitions;
- feeder usage;
- session-cookie reuse;
- basic assertions;
- HTML report generation.

## What the baseline simulation does

Three populations arrive at a steady rate (open model). Each ramps from zero to
its rate over `GATLING_RAMP_SECONDS`, then holds it for `GATLING_STEADY_SECONDS`:

- **bootstrap**: a user opening the app. Login, session check, group list and
  the latest history page run back to back, as the frontend does, and are
  timed together as the `bootstrap` group.
- **history-readers**: a user scrolling back through one group. After the latest
  page it loads older pages with the `beforeTimestamp`/`beforeId` cursor and a
  random think time, until a page is not full or `GATLING_HISTORY_PAGES` is
  reached.
- **mixed-rest**: a user who stays in the app. After login it opens a chat
  (group list, latest page, `mark-read`), then performs `GATLING_MIXED_ACTIONS`
  random actions with think time: 40% switch chat (the same three requests,
  in another group), 40% scroll back one page, 20% open the group details.
  `mark-read` (`POST /api/groups/{id}/read`) is the only write. It sets the
  user's read position to the newest message, as the frontend does, so it
  changes seeded users' unread counts but creates no data.

Users are picked at random from the seeded `u1..uN` accounts. Assertions follow
the starter answers in the plan record:

- failed requests `< 1%`;
- `bootstrap` journey p95 `< 2 s`;
- every request p95 `< 1 s` and p99 `< 1.5 s`. This is looser than the starter
  read-API target because group history has a deliberate 500 ms demo delay.

## What the STOMP proof of concept does

Gatling has no SockJS or STOMP support, so `protocol/StompOverSockJs` builds
the frames by hand: STOMP text frames wrapped in SockJS's JSON-array framing
over Gatling's raw WebSocket. Each virtual user follows the frontend's path:

1. log in and pick a random group that has messages;
2. `GET /ws/info`, as `sockjs-client` does first;
3. open the SockJS WebSocket transport
   `/ws/{server-id}/{session-id}/websocket` (the session cookie from the login
   is sent with the handshake) and wait for the SockJS `o` frame;
4. STOMP `CONNECT`, wait for `CONNECTED`;
5. subscribe to `/topic/group.{groupId}` and
   `/topic/user.{username}.group-updates`;
6. send a group message whose content holds the run id and a correlation id,
   then wait for the broadcast with that correlation id. The wait is recorded
   as `stomp-send-receive`, the send-to-receive latency;
7. stay connected for `GATLING_STOMP_HOLD_SECONDS`, sending STOMP heartbeats if
   the server asked for them;
8. `DISCONNECT` with a receipt, wait for `RECEIPT`, close the WebSocket.

Assertions: no failed requests, SockJS WebSocket connect (`sockjs-open`, handshake included) p95 `< 3 s`, send-to-receive p95
`< 1 s`. The sent messages are saved like normal messages; their content starts
with `gatling run=<runId>`.

## Prerequisites

- Java 25
- Maven 3.6.3+
- `chat-app-backend` running and reachable
- seed data created:
  - `UserSeeder`
  - `GroupSeeder`
  - `MessageSeeder` (so history readers have several pages to load; it also
    fills each group's latest-message summary, which the scenarios use to pick
    a group with messages)

The smoke feeder uses `u1` and `u2`; the baseline picks from `u1..u1000`. Both
use password `5555`, which matches the current seed documentation.

## Run

From `gatling/`:

Name the simulation to run:

```bash
# smoke
mvn gatling:test -Dgatling.simulationClass=com.hello.chatapp.performance.simulation.ChatAppHttpSmokeSimulation

# baseline (defaults: 2 bootstrap users/s + 1 history reader/s + 1 mixed user/s, 30 s ramp, 120 s steady)
mvn gatling:test -Dgatling.simulationClass=com.hello.chatapp.performance.simulation.ChatAppHttpBaselineSimulation

# load profile: the same simulation at higher arrival rates
GATLING_BOOTSTRAP_USERS_PER_SEC=5 GATLING_HISTORY_READERS_PER_SEC=3 GATLING_STEADY_SECONDS=300 \
  mvn gatling:test -Dgatling.simulationClass=com.hello.chatapp.performance.simulation.ChatAppHttpBaselineSimulation

# SockJS/STOMP proof of concept
mvn gatling:test -Dgatling.simulationClass=com.hello.chatapp.performance.simulation.ChatAppStompPocSimulation
```

Reports are written to `target/gatling/<simulation>-<timestamp>/index.html`.
While a run is in progress, compare it with the backend's Grafana dashboards
(see [Monitoring](../docs/records/tasks/04_MONITORING.md)).

## Environment variables

All optional:

| Variable | Default | Used by |
| --- | --- | --- |
| `GATLING_BASE_URL` | `http://localhost:9010` | all; the WebSocket URL is derived from it (`http` to `ws`) |
| `GATLING_PAUSE_MILLIS` | `1000` | smoke pause; minimum history and mixed think time (maximum is twice this) |
| `GATLING_SMOKE_USERS` | `1` | smoke |
| `GATLING_SEED_USER_COUNT` | `1000` | baseline and STOMP feeder (`u1..uN`) |
| `GATLING_USER_PASSWORD` | `5555` | baseline and STOMP feeder |
| `GATLING_BOOTSTRAP_USERS_PER_SEC` | `2` | baseline |
| `GATLING_HISTORY_READERS_PER_SEC` | `1` | baseline |
| `GATLING_MIXED_USERS_PER_SEC` | `1` | baseline |
| `GATLING_MIXED_ACTIONS` | `10` | baseline: actions per mixed REST user after the first chat |
| `GATLING_RAMP_SECONDS` | `30` | baseline |
| `GATLING_STEADY_SECONDS` | `120` | baseline |
| `GATLING_HISTORY_PAGE_SIZE` | `20` | smoke and baseline; `1..100`, the backend maximum |
| `GATLING_HISTORY_PAGES` | `5` | baseline: most pages per history reader, including the latest |
| `GATLING_STOMP_USERS` | `1` | STOMP proof of concept |
| `GATLING_STOMP_HOLD_SECONDS` | `10` | STOMP proof of concept: connected time before `DISCONNECT` |

## Next steps

- add Maven Wrapper if the team wants wrapper-based commands;
- add the media control-plane APIs;
- add report-artifact instructions for CI;
- add connection-capacity and messaging profiles on top of the STOMP proof of
  concept, with missing/duplicate message checks.
