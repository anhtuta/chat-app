# Testing

How chat-app tests are classified, where they run, and how features are traced
to tests. The plan and decisions behind this folder are in
[record 46](../records/tasks/46_TEST_TAXONOMY_AND_AUTOMATION_PLAN.md).

| Doc | Use it for |
|---|---|
| [test-taxonomy.md](./test-taxonomy.md) | Test level, runner, wiring, stub, environment, tags; terms; classification checklist |
| [execution-policy.md](./execution-policy.md) | Where each kind of test runs, tag gates, CI workflows |
| [matrix-conventions.md](./matrix-conventions.md) | Traceability matrix columns and statuses |
| [plan-template.md](./plan-template.md) | Template for a feature's test plan |
| [features/](./features/) | One folder per feature: `matrix.csv` (what to test, and its status) and `plan.md` (how the missing tests get written) |

## Adding a feature

1. Write the feature doc in `docs/features/`.
2. Write `docs/testing/features/<feature>/matrix.csv` from it, with every row
   `planned` ([conventions](./matrix-conventions.md)).
3. Copy [plan-template.md](./plan-template.md) to `plan.md` in the same folder
   and have it reviewed.
4. Write the tests with the feature, in the same PR, and update the matrix rows.

A bug fix or a single new scenario needs only a matrix row, not a plan. Test code
stays in its own project (`chat-app-backend/`, `chat-app-frontend/`, `e2e/`,
`gatling/`, `media-processing/`).

## P0 coverage

`P0` rows that are `done`, per feature. The target is 100%. Update this table
when a `P0` row is added or changes status.

| Feature | `P0` done |
|---|---|
| [group-roles-and-permissions](./features/group-roles-and-permissions/matrix.csv) | 21 of 21 |
| [authentication](./features/authentication/matrix.csv) | 13 of 17 |
| [messaging](./features/messaging/matrix.csv) | 6 of 10 |
| [group-chat](./features/group-chat/matrix.csv) | 5 of 14 |
| [realtime-delivery](./features/realtime-delivery/matrix.csv) | 5 of 8 |
| [media-messages](./features/media-messages/matrix.csv) | 7 of 12 |
| [sidebar-and-unread](./features/sidebar-and-unread/matrix.csv) | 3 of 6 |

## Running tests

Backend (from `chat-app-backend/`):

```sh
make test.be.ut          # unit tests (Surefire)
make test.be.it          # integration tests (Failsafe; includes Docker-backed RustFS tests)
make test.be.it.h2       # integration tests except the Docker-backed ones
make test.be.it.docker   # only the Docker-backed RustFS tests (@Tag("docker"))
make test.be             # both unit and integration tests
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
make test.e2e            # all specs except @mutate and @multi_instance
make test.e2e.smoke      # @smoke only
make test.e2e.mutate     # also @mutate: writes to the database behind :9010
```

From `e2e/`, the same selection works with `pnpm test --grep @smoke` or
`E2E_ALLOW_MUTATION=1 pnpm test`.

Tests that write data run on an ephemeral stack, which can run next to the dev
stack. CI runs the same commands (from `chat-app-backend/`, with Docker running):

```sh
make test.e2e.smoke.ephemeral    # @smoke tests, as in PR CI
make test.e2e.mutate.ephemeral   # @mutate tests
make test.e2e.multi.ephemeral    # @multi_instance tests, with two backend instances
make test.gatling.ephemeral      # Gatling smoke simulation (needs Maven)
```

> `make test.e2e.mutate` writes to the database behind `:9010`. Use it only when
> that database is disposable.

Performance (from `gatling/`): see [gatling/README.md](../../gatling/README.md).
