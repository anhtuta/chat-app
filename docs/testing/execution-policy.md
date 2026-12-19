# Execution policy

Where and when each kind of test runs. Terms are defined in the [test
taxonomy](./test-taxonomy.md).

> The plan and decisions behind this policy are in
> [record 46](../records/tasks/46_TEST_TAXONOMY_AND_AUTOMATION_PLAN.md).

## Environments

| Environment | Writes app data? | What runs | When |
|---|---|---|---|
| **PR CI** | No | Backend unit + H2 tests, `media-processing` tests, frontend lint / typecheck / tests, `@smoke` E2E | Every pull request |
| **local** | No (shared dev database) | Anything read-only; developer iteration | Any time; not required to merge |
| **ephemeral stack** | Yes | `@mutate`, `@multi_instance`, Docker-backed backend integration tests, Gatling smoke | Weekly, manual |
| **staging** | No | Read-only `@smoke` with the seed accounts | After deploy, manual (once the server exists) |

## Tags and gates

| Tag | Gate | Touches | Where |
|---|---|---|---|
| *(none)* | — | Read-only or denied calls | Any |
| `@smoke` | — | Small, fast subset | PR CI, local, staging |
| `@mutate` | `E2E_ALLOW_MUTATION=1` | App data in Postgres / RustFS | Ephemeral stack only |
| `@multi_instance` | `E2E_MULTI_INSTANCE=1` | Two or more backend instances | Ephemeral stack only (`multi-instance` profile) |

`@smoke` is selection only; a test tagged `@smoke` and `@mutate` still needs the
mutation gate.

## Enforcement

- A `@mutate` spec carries the tag **and** calls `skipUnlessMutationAllowed()`
  from `e2e/helpers/gates.ts`. A `@multi_instance` spec calls
  `skipUnlessMultiInstance()`.
- `e2e/playwright.config.ts` excludes `@mutate` and `@multi_instance`
  (`grepInvert`) unless `E2E_ALLOW_MUTATION=1` / `E2E_MULTI_INSTANCE=1` is set,
  so they cannot run by accident against the dev database. The gate in the spec
  is the second check, for a spec selected some other way.
- `--grep @smoke` keeps the `setup` project, because it is a dependency of the
  authenticated project.
- A `@mutate` matrix row is `done` only after a green ephemeral-stack run.

## Ephemeral stack

`make test.e2e.smoke.ephemeral`, `test.e2e.mutate.ephemeral`,
`test.e2e.multi.ephemeral` and `test.gatling.ephemeral` run
`e2e/scripts/run-ephemeral.sh`, which:

1. builds the frontend and the backend image from the working tree;
2. starts the Compose project `chat-e2e` (`docker-compose.yml` +
   `docker-compose.e2e.yml`) with its own Postgres, Redis, RabbitMQ and RustFS;
   `instance-1` runs the Flyway migrations at startup;
3. runs `UserSeeder` → `GroupSeeder` → `MessageSeeder` inside the `instance-1`
   container;
4. for the multi-instance suite, starts `instance-2`;
5. runs the tagged tests or the Gatling simulation, then always removes the
   containers and volumes. On failure it prints the last app logs first.

A fresh database per run means no cleanup and no clash with people using the
shared seed accounts. Postgres, Redis and RabbitMQ publish no host ports. The
app is on `:19010` / `:19011` and RustFS on `:19100`.

The ports are fixed, so only one ephemeral stack can run at a time and a second
run stops with an error. If a run was killed before teardown, remove its stack
with `docker compose -p chat-e2e down -v`.

## CI

Workflows live in `.github/workflows/`.

| Workflow | Trigger | Runs |
|---|---|---|
| `pr.yml` | Pull request | PR CI scope above. `@smoke` runs on its own ephemeral stack. Docker-backed backend integration tests are excluded by their `docker` JUnit tag (GitHub runners have Docker, so `DockerAvailability` alone does not skip them). |
| `weekly.yml` | Monday 03:00 GMT+7 (`cron: '0 20 * * 0'`, UTC) + manual dispatch | Ephemeral stack scope above |
| `staging.yml` | Manual dispatch; skipped until the repository variable `STAGING_BASE_URL` is set | Read-only `@smoke` against staging |

- Playwright, Surefire / Failsafe and Gatling reports are uploaded as artifacts.
- A failed weekly run opens a GitHub issue labelled `weekly-e2e` with a link to
  the run, or comments on the open one.
- GitHub runs the schedule from `main` only, and disables it after 60 days
  without repository activity.
- The PR workflow is not a required check on `main` for now.
