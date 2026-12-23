# Test taxonomy

The shared vocabulary for chat-app tests. Read it before adding a test or a
[traceability-matrix](./matrix-conventions.md) row. [Execution
policy](./execution-policy.md) says where each kind of test runs.

Background and decisions: [record 46](../records/tasks/46_TEST_TAXONOMY_AND_AUTOMATION_PLAN.md).

## The six axes

A test has one value on each axis. No axis implies another: Playwright does not
imply a database write, and an ephemeral stack does not imply `@mutate`.
`dependency` and `tags` may hold several values.

| Axis | Question answered | Values |
|---|---|---|
| **Test level** | What product boundary is proven? | `unit`, `api`, `component`, `browser E2E`, `external integration`, `performance`, `manual` |
| **Runner** | What executes the test? | `JUnit`, `Vitest`, `Playwright`, `Gatling` |
| **Wiring** | How is the browser connected to the backend? | `be`, `be_stub` (empty when there is no browser) |
| **Dependency** | Which real external system must behave correctly for the test to prove its point? | `postgres`, `redis`, `rabbitmq`, `object_storage`, `media_worker` (empty when none) |
| **Environment** | Where does it run? | `PR CI`, `local`, `ephemeral stack`, `staging` |
| **Tags** | Which suite selection or side effects apply? | `@smoke`, `@mutate`, `@multi_instance` |

## Test levels

- **unit**: one class or function; collaborators mocked; no Spring context, no
  browser. Backend `FooTest` with Mockito; frontend Vitest tests of
  `src/utils/**`.
- **api**: backend behavior through an in-process Spring context (MockMvc /
  `@SpringBootTest` on H2); no real network port, no browser.
- **component**: a React component or client-side logic in a JS DOM (Vitest +
  Testing Library).
- **browser E2E**: a user journey through a browser against a running backend.
- **external integration**: behavior that mocks cannot prove, against a real
  dependency: Postgres, Redis, RabbitMQ, RustFS / S3, the `media-processing`
  worker (ffmpeg), or several backend instances sharing them. The
  `dependency` column names which; such a test lists at least one.
- **performance**: throughput and latency under controlled load (Gatling,
  `bot-simulator`).
- **manual**: verified by a person on purpose, e.g.
  [`29__MANUALLY_TESTS.md`](../records/tasks/29__MANUALLY_TESTS.md).

### Test level is not the file suffix

In `chat-app-backend`, `FooTest` runs in Surefire and `FooIntegrationTest` in
Failsafe (see `.claude/rules/java-tests.md`). That split is how Maven selects
tests, not a test level: a `FooIntegrationTest` can be `api` (Spring context on
H2) or `external integration` (Docker RustFS, via `DockerAvailability`).

## Runners

- **JUnit**: backend and `media-processing` tests (Maven Surefire / Failsafe).
- **Vitest**: frontend unit and component tests.
- **Playwright**: browser E2E tests in `e2e/`.
- **Gatling**: performance simulations in `gatling/`.

`bot-simulator` is a load generator, not a runner with assertions; a scenario
verified with it is `performance` + `manual`.

## Wiring

Wiring applies to browser tests only. Leave it empty for every other test.

- **`be`** (real backend): Playwright → Vite dev server proxy (`:3000`) or
  Spring static (`:9010`) → real backend → real Postgres / Redis / RabbitMQ.
- **`be_stub`**: the same path, with named requests intercepted by
  `page.route`. The faked collaborator goes in the `stub` column. Only delaying
  a request that then continues unchanged, e.g. to observe a busy state, stays
  `be`.

`stub` values (add a new one here when a test needs it):

| `stub` | When |
|---|---|
| *(empty)* | Nothing is faked |
| `fault_route` | A route returns an injected error |
| `history_get` | Message history GET is answered with prepared rows |
| `upload_put` | The media upload PUT is answered by the route |

Do not invent wiring values for H2 vs Postgres, single vs multiple instances,
or STOMP vs REST. Use `test_level`, `dependency`, `environment`, `tags` or
`notes`.

## Dependencies

`dependency` names the real external systems whose behavior the test proves.
Separate several with a space: `object_storage media_worker`.

| `dependency` | The test needs a real… |
|---|---|
| *(empty)* | Nothing external: mocks, or in-process stand-ins such as H2 |
| `postgres` | Postgres: row locks, concurrent transactions, native SQL, `timestamptz`, Flyway migrations validated against the entities |
| `redis` | Redis: Spring Session shared or invalidated across requests or instances |
| `rabbitmq` | RabbitMQ: realtime fan-out between backend instances |
| `object_storage` | RustFS / S3: uploads, presigned URLs, CORS, deletes |
| `media_worker` | The `media-processing` worker running ffmpeg |

- **H2 is not a dependency.** It runs inside the test JVM and is the default
  database of every Spring test. A test on H2 is `api` with an empty
  `dependency`. A test that only Postgres can prove is `external integration`
  with `postgres`.
- **Running on Postgres is not enough.** A Spring test can opt into a
  disposable Postgres (`PostgresContainerSupport`). If what it proves would
  hold on H2 too, it is still `api` with an empty `dependency`. List `postgres`
  only when the assertion depends on Postgres behavior.
- **List what the test is about, not everything it touches.** A browser test
  with `be` wiring runs on the whole stack. Leave `dependency` empty unless the
  test proves one system, e.g. an upload that needs `object_storage`.
- **Several backend instances are a tag, not a dependency**: `@multi_instance`.
  A cross-instance test usually also lists `rabbitmq` or `redis`.
- Add a new value here when a test needs a system not listed.

## Environments

- **PR CI**: GitHub Actions on every pull request (not a required check).
  The same commands also run on a developer machine; the value means "in the
  pull request scope", not "CI only".
- **local**: a developer machine with `make upd` + `make run.be` (and
  `pnpm dev`). Shared dev database. Not required to merge.
- **ephemeral stack**: a disposable Compose project with its own Postgres,
  migrated and seeded, torn down after the run. Isolation for writes; not a test
  level or wiring.
- **staging**: the deployed server (coming soon). Same seed accounts as local.
  Read-only tests only.

## Tags (Playwright)

- **`@smoke`**: a small, fast confidence subset. Selection only: it permits no
  writes and no extra infrastructure.
- **`@mutate`**: the browser test successfully writes app data (sends a message,
  creates a group, uploads media). Ephemeral stack only. Writes that only
  viewing causes do not count: the login session, and the read cursor that
  `POST /api/groups/{id}/read` moves when a chat is opened. Otherwise every
  chat page test would be `@mutate`.
- **`@multi_instance`**: needs two or more backend instances (cross-instance
  realtime through RabbitMQ). Ephemeral stack only.

Apply a tag with Playwright's `tag` option on the test or describe
(`test("…", { tag: "@smoke" }, …)`), not in the title.

`@mutate` and `@multi_instance` are independent. Tags are for Playwright only:
never tag a JUnit test `@mutate`, because the tag means a *browser* test wrote
data.

## Terms

Use:

- "real backend" for `be` wiring;
- "ephemeral stack" for the disposable Compose project;
- `api` or `external integration` for what a backend test proves.

Avoid:

- calling JUnit, Vitest, Playwright or Gatling a test level (they are runners);
- "integration test" as a test level (`FooIntegrationTest` is a file-name
  convention only);
- "live" on its own (say "real backend", "ephemeral stack" or "staging");
- "throwaway stack" (say "ephemeral stack");
- `smoke`, `ephemeral`, `unit` or `manual` as wiring values;
- "automated" as a matrix status (use `done`).

## Classification checklist

For each new test or matrix row, answer in order:

1. What product boundary must be proven: unit, api, component, browser E2E,
   external integration, performance, or manual?
2. Which runner fits that boundary?
3. If it uses a browser: real backend (`be`), or named fakes (`be_stub` +
   `stub`)?
4. Does it need a real external system (Postgres locks or SQL, Redis
   sessions, RabbitMQ fan-out, RustFS, the media-processing worker)? Then it
   is external integration; list the systems in `dependency` and pick the
   environment.
5. Does it need more than one backend instance? Tag `@multi_instance`.
6. Can it successfully write app data from the browser? Tag `@mutate`, gate it,
   ephemeral stack only.
7. Is it a fast merge-confidence case? It may also be `@smoke`; that relaxes no
   other rule.

## Examples

- `StringUtilTest`: unit, JUnit, no wiring, PR CI.
- A permission denial through the Spring context on H2: api, JUnit, no wiring,
  no dependency, PR CI.
- A `@DataJpaTest` repository query on H2: api, JUnit, no wiring, no
  dependency, PR CI.
- A kick racing a demotion, proven with Postgres row locks: external
  integration, JUnit, no wiring, `postgres`, ephemeral stack (weekly).
- A composer validation message: component, Vitest, no wiring, PR CI.
- `login.spec.ts` "renders login form": browser E2E, Playwright, `be`, PR CI,
  `@smoke`.
- `chat.spec.ts` "sends a message in public chat": browser E2E, Playwright,
  `be`, ephemeral stack, `@mutate`.
- A history error banner with history GET faked: browser E2E, Playwright,
  `be_stub`, `stub=fault_route`; not `@mutate`.
- A message sent on instance 1 appearing for a user on instance 2: external
  integration, Playwright, `be`, `rabbitmq`, ephemeral stack, `@mutate` +
  `@multi_instance`.
- `S3ObjectStorageProviderIntegrationTest` against Docker RustFS: external
  integration, JUnit, no wiring, `object_storage`, ephemeral stack (weekly).
- `ChatAppHttpSmokeSimulation`: performance, Gatling, no wiring, ephemeral
  stack (weekly).
