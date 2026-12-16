# Execution policy

Where and when each kind of test runs. Terms are defined in the [test
taxonomy](./test-taxonomy.md).

> Status: tags and gates are in place (Phase 2). The ephemeral stack (Phase 3)
> and GitHub Actions workflows (Phase 4) of
> [record 46](../records/tasks/46_TEST_TAXONOMY_AND_AUTOMATION_PLAN.md) are not
> implemented yet. Until then, `make test.e2e.mutate` writes to whatever
> database is behind `:9010`; point it at a disposable one.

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

## Ephemeral stack (planned, Phase 3)

A Compose project per run (`chat-e2e-<id>`) with its own Postgres volume:
`make db.migrate`, the seeders (`UserSeeder` → `GroupSeeder` →
`MessageSeeder`), the tests, then teardown with volumes removed. A fresh
database per run means no cleanup and no clash with people using the shared
seed accounts.

## CI (planned, Phase 4)

| Workflow | Trigger | Runs |
|---|---|---|
| `pr.yml` | Pull request | PR CI scope above. The backend runs through Docker Compose. Docker-backed backend integration tests are excluded explicitly (GitHub runners have Docker, so `DockerAvailability` alone does not skip them). |
| `weekly.yml` | Monday 03:00 GMT+7 (`cron: '0 20 * * 0'`, UTC) + manual dispatch | Ephemeral stack scope above |
| `staging.yml` | Manual dispatch; disabled until staging exists | Read-only `@smoke` against staging |

- Playwright, Surefire / Failsafe and Gatling reports are uploaded as artifacts.
- A failed weekly run opens a GitHub issue labelled `weekly-e2e` with a link to
  the run, or comments on the open one.
- The PR workflow is not a required check on `main` for now.
