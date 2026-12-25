# Test Taxonomy and Automation Plan

> Status: done. The remaining tests are written from each feature's
> `docs/testing/features/<feature>/plan.md`; their coverage is tracked in
> `docs/testing/README.md`.

## Intro

chat-app has tests in four runners: JUnit (backend unit and integration),
Vitest (frontend), Playwright (`e2e/`) and Gatling (`gatling/`). What it lacks is
a shared vocabulary and rules for where each test may run:

- The `FooTest` / `FooIntegrationTest` suffix decides **which Maven plugin runs
  the test** (Surefire or Failsafe), but it is also used as a stand-in for
  **what the test proves**. Today it covers mock-only unit tests, Spring-context
  tests on H2, and Docker-backed RustFS tests (`DockerAvailability`).
- Playwright specs are not tagged. `chat.spec.ts` "sends a message in public
  chat" writes to whatever database the backend uses, usually the shared local
  dev Postgres, and nothing gates it.
- There is no CI. Nothing runs on a pull request.
- No document maps a feature's scenarios to the tests that cover them.

This plan adapts a taxonomy, execution policy and traceability-matrix convention
used in another project (Python / Next.js / Postgres / Playwright) to chat-app.
The ideas carry over; the stack-specific parts (Next.js BFF, Git-host
integration, SSO cookies, QC spreadsheets) are translated or dropped.

This document is the plan and, later, the implementation record. The lasting
reference docs it produces live in a new `docs/testing/` folder.

## Decisions

| Topic | Decision |
|---|---|
| Location | New `docs/testing/` folder for the reference docs and matrices; this record tracks the work. |
| Traceability matrix | Yes, one CSV per feature. No imported test-case CSV: rows are written by dev from `docs/features/`. |
| Staging | No staging server yet, but one is coming. Keep `staging` as an environment value; jobs targeting it are defined but not wired until it exists. Staging uses the same seed accounts as local and runs read-only tests only. |
| CI | Add GitHub Actions now. The backend and its infrastructure run through Docker Compose, the same as `make start`. |
| Scheduled runs | Weekly, Monday 03:00 GMT+7 (cron `0 20 * * 0`, Sunday 20:00 UTC), plus manual dispatch. |
| Writes | `@mutate` and `@multi_instance` run only on an ephemeral stack: a fresh database per run, no cleanup, no clash with people sharing the seed accounts. |
| PR CI scope | Backend unit and H2 tests, `media-processing` tests, frontend checks, `@smoke` E2E. Docker-backed backend integration tests (RustFS) run weekly only. |
| Weekly scope | `@mutate`, `@multi_instance`, Docker-backed backend integration tests, Gatling smoke profile. |
| Branch protection | Not now; the PR workflow is not a required check. |
| Failure reporting | A failed weekly run opens a GitHub issue labelled `weekly-e2e`, or comments on the open one. |
| Remaining tests | Tracked per feature in `docs/testing/features/<feature>/plan.md` and the `P0` coverage table of `docs/testing/README.md`, not in this record. |

## The six axes

A test has one value on each axis. No axis implies another: Playwright does not
imply a database write, and an ephemeral stack does not imply `@mutate`.
`dependency` and `tags` may hold several values.

| Axis | Question answered | chat-app values |
|---|---|---|
| **Test level** | What product boundary is proven? | `unit`, `api`, `component`, `browser E2E`, `external integration`, `performance`, `manual` |
| **Runner** | What executes the test? | `JUnit`, `Vitest`, `Playwright`, `Gatling` |
| **Wiring** | How is the browser connected to the backend? | `be`, `be_stub` (empty when there is no browser) |
| **Dependency** | Which real external system must behave correctly for the test to prove its point? | `postgres`, `redis`, `rabbitmq`, `object_storage`, `media_worker` (empty when none; H2 is not one) |
| **Environment** | Where does it run? | `PR CI`, `local`, `ephemeral stack`, `staging` |
| **Tags** | Which suite selection or side effects apply? | `@smoke`, `@mutate`, `@multi_instance` |

### Test levels

- **unit**: one class or function; collaborators mocked; no Spring context, no
  browser. Backend `FooTest` with Mockito, frontend Vitest utils.
- **api**: backend behavior through an in-process Spring context (MockMvc /
  `@SpringBootTest` on H2); no real network port, no browser. Comparable to
  FastAPI `TestClient` in the source project.
- **component**: a React component or client-side logic in a JS DOM (Vitest +
  Testing Library).
- **browser E2E**: a user journey through a browser against a running backend.
- **external integration**: behavior that mocks cannot prove, against a real
  dependency: Postgres, Redis, RabbitMQ, RustFS / S3, the `media-processing`
  worker (ffmpeg), or several backend instances sharing them.
- **performance**: throughput / latency under controlled load (Gatling,
  `bot-simulator`). New level; the source project had none.
- **manual**: verified by a person on purpose, e.g.
  [`29__MANUALLY_TESTS.md`](./29__MANUALLY_TESTS.md).

The Surefire / Failsafe split stays as is. It is selection by suffix, not a test
level: a `FooIntegrationTest` can be `api` (H2) or `external integration`
(Docker RustFS).

### Wiring

- **`be`**: Playwright → Vite dev server proxy (`:3000`) or Spring static
  (`:9010`) → real backend → real Postgres / Redis / RabbitMQ.
- **`be_stub`**: same path, with named requests intercepted by `page.route`. The
  faked collaborator goes in the `stub` column (e.g. `fault_route`,
  `history_get`, `upload_put`). Only delaying a request that then continues
  unchanged stays `be`.

There is no BFF and no Git host in chat-app, so `bff`, `bff_stub` and `live_git`
are not used. Do not invent wiring values for H2 vs Postgres, single vs multiple
instances, or STOMP vs REST: use `test_level`, `dependency`, `environment`,
`tags` or `notes`.

### Environments

| Environment | What it is | When |
|---|---|---|
| **PR CI** | GitHub Actions on every pull request. Unit, api, component, `@smoke` E2E. No `@mutate`, no `@multi_instance`. | Every pull request; not a required check |
| **local** | Developer machine: `make upd` + `make run.be` (+ `pnpm dev`). | Iteration; not required to merge |
| **ephemeral stack** | A disposable Compose project with its own Postgres, migrated and seeded, torn down after the run. | `@mutate`, `@multi_instance`; weekly / manual |
| **staging** | Deployed server (not available yet). Same seed accounts as local. Read-only tests only: it proves the deployment (config, networking, real infrastructure), not write paths. | After deploy; weekly / manual |

### Tags (Playwright)

| Tag | Gate | Meaning | Where |
|---|---|---|---|
| *(none)* | — | Read-only or denied calls | Any |
| `@smoke` | — | Small, fast confidence subset. Selection only; allows no writes. | PR CI, local |
| `@mutate` | `E2E_ALLOW_MUTATION=1` | The browser test successfully writes app data (send message, create group, upload media) | Ephemeral stack only. Never local dev, PR CI or staging. |
| `@multi_instance` | `E2E_MULTI_INSTANCE=1` | Needs ≥ 2 backend instances (cross-instance realtime via RabbitMQ) | Ephemeral stack only (`multi-instance` profile) |

`@mutate` and `@multi_instance` are independent. JUnit integration tests are
never tagged `@mutate`: the tag means a *browser* test wrote data.

### Terms to use and avoid

- Use "real backend" for `be` wiring; "ephemeral stack" for the disposable
  Compose project.
- Do not call JUnit, Vitest, Playwright or Gatling a test level; they are
  runners.
- Do not say "integration test" for a test's level; say `api` or
  `external integration`. `FooIntegrationTest` stays as a file-name convention
  only.
- Avoid "live" on its own; say "real backend", "ephemeral stack" or "staging".
- Matrix status is `done`, not "automated".

### Classification checklist

For each new test or matrix row, answer in order:

1. What product boundary must be proven: unit, api, component, browser E2E,
   external integration, performance, or manual?
2. Which runner fits that boundary?
3. If it uses a browser: real backend (`be`), or named fakes (`be_stub` +
   `stub`)?
4. Does it need a real external dependency (RabbitMQ fan-out, RustFS,
   media-processing worker)? Then it is external integration; name it in
   `dependency` and decide the environment.
5. Does it need more than one backend instance? Tag `@multi_instance`.
6. Can it successfully write app data from the browser? Tag `@mutate`, gate it,
   ephemeral stack only.
7. Is it a fast merge-confidence case? It may also be `@smoke`; that relaxes no
   other rule.

## Traceability matrix

One CSV per feature in `docs/testing/features/<feature>/matrix.csv`, with
`<feature>` named after the matching `docs/features/*.md` file (e.g.
`group-roles-and-permissions`). Matrices are hand-edited; there is no
generator.

Columns:

`id`, `title`, `preconditions`, `steps`, `expected_result`, `feature`,
`priority`, `test_level`, `runner`, `wiring`, `stub`, `dependency`, `environment`, `tags`, `test_id`,
`automation_status`, `notes`

- `id`: feature prefix + number, e.g. `GRP-001`. Never reused.
- `preconditions`, `steps`, `expected_result`: state needed before step 1,
  numbered actions, and what must be true after them. Written once per row (not
  pipe-separated).
- `priority`: `P0` / `P1` / `P2`.
- `test_level`, `runner`, `wiring`, `stub`, `dependency`, `environment`, `tags`:
  pipe-separated and aligned by position when a row is covered at more than one
  level (e.g. `api|browser E2E`, `JUnit|Playwright`). Collapse identical values
  (`PR CI|PR CI` → `PR CI`).
- `test_id`: test class / method or spec file + title, pipe-separated.

| `automation_status` | Meaning |
|---|---|
| `planned` | In scope, no test mapped yet |
| `partial` | Related tests exist, but some assertion, level or reference is missing |
| `done` | Every result in `expected_result` is asserted at every listed runner / wiring token |
| `manual_only` | Verified by a person; no automation planned |

A weaker substitute does not make a row `done`: an `api` test does not cover a
row whose `runner` includes `Playwright`. A `@mutate` row is `done` only after a
green ephemeral-stack run. Target 100% of `P0` rows `done`.

Dropped from the source convention: the QC test-case CSV, categories A–F,
`coverage_type`, and the legacy `layer` / `harness` columns.

## Phases

### Phase 1 — Reference docs and rule

> Done. The docs mark Phases 2–4 features (tags, gates, ephemeral stack, CI)
> as planned until those phases land.

No code changes.

- `docs/testing/README.md`: catalog of the docs below and the run commands.
- `docs/testing/test-taxonomy.md`: the five axes, terms and checklist above.
- `docs/testing/execution-policy.md`: environments, tags, gates, enforcement.
- `docs/testing/matrix-conventions.md`: matrix columns and statuses.
- `.claude/rules/testing.md`, scoped by `paths:` to `e2e/**`, `**/*Test.java`,
  `**/*.test.ts*` and `docs/testing/**`, pointing to those docs.
- Link `docs/testing/` from `CLAUDE.md` and `docs/README.md`.

### Phase 2 — Tags and safety gates

> Done. The default run (`make test.e2e`) now skips the two send-message tests;
> `make test.e2e.mutate` runs them. Opening a chat calls
> `POST /api/groups/{id}/read`, so even the read-only chat tests move the seed
> user's read cursor. Such writes caused only by viewing (session, read
> cursor) do not make a test `@mutate`; the taxonomy says so.

- `e2e/helpers/gates.ts`: `skipUnlessMutationAllowed()` and
  `skipUnlessMultiInstance()`.
- `playwright.config.ts`: default run excludes `@mutate` and `@multi_instance`
  (`grepInvert`).
- Tag the existing specs: `login.spec.ts` → `@smoke`; the two send-message
  tests in `chat.spec.ts` → `@mutate`; read-only chat tests → `@smoke` where
  fast.
- Make targets in `chat-app-backend/Makefile`: `test.e2e.smoke`,
  `test.e2e.mutate` (sets `E2E_ALLOW_MUTATION=1`).

### Phase 3 — Ephemeral stack

> Done, with these differences from the plan below:
>
> - One fixed project name (`chat-e2e`) and fixed ports instead of a name per
>   run: simpler to debug, but only one ephemeral stack at a time per machine.
> - `instance-1` runs Flyway at startup (`SPRING_FLYWAY_ENABLED`), and the
>   seeders run inside its container (`SEED_DB_URL`). Nothing on the host
>   connects to a database, so a run cannot reach the dev one by mistake.
> - The frontend build is mounted read-only instead of copied into `static/`, so
>   a run changes no tracked files.
> - `multi-instance.spec.ts` is the first `@multi_instance` test: a group message
>   sent on instance 1 reaches a user on instance 2.
> - The Docker-backed JUnit suites carry `@Tag("docker")`, so Phase 4 can
>   exclude them from PR CI with `-DexcludedGroups=docker`.

- A Compose project name per run (`chat-e2e-<id>`), its own Postgres volume,
  `make db.migrate`, the seeders (`UserSeeder` → `GroupSeeder` →
  `MessageSeeder`), then teardown with volumes removed.
- `make test.e2e.mutate.ephemeral` and `make test.e2e.multi.ephemeral` (the
  latter with the `multi-instance` profile).
- `make test.be.it.docker` for the Docker-backed external-integration JUnit
  tests (RustFS), so the weekly run can select them apart from the H2 ones.

### Phase 4 — GitHub Actions CI

> Done. `pr.yml` is green on GitHub. `weekly.yml` can only run once it is on
> `main`; until then its test commands have only been run locally, and its
> failure-issue step not at all. Notes:
>
> - Playwright jobs are pinned to Ubuntu 24.04, because Playwright 1.60 does not
>   support 26.04 (`ubuntu-latest`).
> - `ChatAppApplicationTests` mocks the beans that contact RabbitMQ at startup.
>   It used to pass only where a broker was running.
> - Both E2E workflows use the ephemeral stack script, which gained `smoke` and
>   `gatling` suites, so every CI command also runs locally.
> - `ChatAppHttpSmokeSimulation` turned out to be read-only (login, groups,
>   history). It still runs on the ephemeral stack, which gives it seeded data.
> - `staging.yml` is skipped until the repository variable `STAGING_BASE_URL` is
>   set.

- `.github/workflows/pr.yml` on pull requests:
  - backend: `make test.be.ut` and the H2-only `test.be.it`. Docker-backed
    ITs are excluded: GitHub runners have Docker, so `DockerAvailability`
    alone would not skip them. Exclude them explicitly (e.g. a JUnit `@Tag`
    filtered by Failsafe);
  - media-processing: `make test` in `media-processing/`;
  - frontend: `pnpm lint`, `pnpm typecheck`, `pnpm test`;
  - e2e: bring up the stack with Docker Compose (infra + backend image),
    migrate, seed, run `@smoke`, tear down.
- `.github/workflows/weekly.yml` (`schedule: cron '0 20 * * 0'`, i.e. Monday
  03:00 GMT+7, + manual dispatch), all on an ephemeral stack:
  - `@mutate` and `@multi_instance` Playwright runs;
  - Docker-backed backend integration tests;
  - Gatling smoke profile (`ChatAppHttpSmokeSimulation`, see
    `gatling/README.md`). It writes messages, so it runs on the ephemeral
    stack too.
- `staging.yml` stub (manual dispatch, disabled until the staging server
  exists): read-only `@smoke` against staging with the seed accounts.
- Upload Playwright report and Surefire / Failsafe reports as artifacts.
- Failure reporting for the weekly run: on failure, open a GitHub issue
  labelled `weekly-e2e` with a link to the run, or comment on the open one if
  it exists. GitHub's default email to the workflow's last editor stays on.

### Phase 5 — Traceability matrices

> Done for this record. Each feature has a folder,
> `docs/testing/features/<feature>/`, with its `matrix.csv` and a `plan.md` for
> the missing tests; new features follow the same steps
> (`docs/testing/README.md`). The reference matrix,
> `group-roles-and-permissions`, was written first and its plan is approved. All
> seven matrices exist: 259 rows, with 41 of 80 `P0` rows `done` when this
> record closed (per feature in `docs/testing/README.md`). Notes:
>
> - A sixth axis, `dependency`, names the real external system a test proves,
>   instead of splitting `external integration` into several levels. Every
>   matrix has the column.
> - JUnit tests can run on a disposable Postgres: `PostgresContainerSupport`
>   starts one container per test JVM and gives each test class its own
>   database, migrated by Flyway. `PostgresSchemaIntegrationTest` uses it; it is
>   tagged `docker`, so it runs weekly.
> - The missing tests are written next, starting with the reference plan. The
>   six other plans are deferred; each is written before that feature's tests.
>
> Decided for `GRP-039`: the server ends a user's group subscription when their
> kick, ban or leave commits, instead of relying on the client (record 15 Task
> 12.5).
> The code change and its test are phase 3 of that feature's plan.

- Start with one feature, `group-roles-and-permissions`, as the reference
  matrix.
- Then the remaining `docs/features/` files, P0 rows first.
- Write a test plan per feature from `docs/testing/plan-template.md`.
- Record each feature's `P0` coverage in `docs/testing/README.md`.

## Open questions

None. All questions are answered; see [Decisions](#decisions).
