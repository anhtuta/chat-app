# Testing

How chat-app tests are classified, where they run, and how features are traced
to tests. The plan and decisions behind this folder are in
[record 46](../records/tasks/46_TEST_TAXONOMY_AND_AUTOMATION_PLAN.md).

| Doc | Use it for |
|---|---|
| [test-taxonomy.md](./test-taxonomy.md) | Test level, runner, wiring, stub, environment, tags; terms; classification checklist |
| [execution-policy.md](./execution-policy.md) | Where each kind of test runs, tag gates, CI workflows |
| [matrix-conventions.md](./matrix-conventions.md) | Traceability matrix columns and statuses |
| `matrix/` | One traceability matrix per feature (none yet; Phase 5) |

## Running tests

Backend (from `chat-app-backend/`):

```sh
make test.be.ut          # unit tests (Surefire)
make test.be.it          # integration tests (Failsafe; includes Docker-backed RustFS tests)
make test.be             # both
./mvnw test -Dtest=GroupServiceTest                          # single unit test class
./mvnw test-compile failsafe:integration-test failsafe:verify -Dit.test=FooIntegrationTest  # single IT
```

Frontend (from `chat-app-frontend/`):

```sh
pnpm lint && pnpm typecheck
make test                          # all Vitest tests once
make test.file FILE=joinLinks      # single file
```

Media processing (from `media-processing/`):

```sh
make test
```

E2E (backend running on `:9010`, from `chat-app-backend/`):

```sh
make test.e2e            # all Playwright specs
```

> `make test.e2e` currently also runs specs that write data (e.g. sending a
> message) against your local database. Tag-based targets (`test.e2e.smoke`,
> `test.e2e.mutate.ephemeral`, …) come with Phases 2 and 3.

Performance (from `gatling/`): see [gatling/README.md](../../gatling/README.md).
