---
paths:
  - "e2e/**"
  - "gatling/**"
  - "**/*Test.java"
  - "**/*.test.{ts,tsx}"
  - "docs/testing/**"
  - "docs/features/**"
---

# Testing taxonomy

Before adding or classifying a test or a traceability-matrix row, read `docs/testing/test-taxonomy.md` and follow its classification checklist. Where tests may run is in `docs/testing/execution-policy.md`; matrix columns and statuses are in `docs/testing/matrix-conventions.md`.

- Use only the defined values: test level (`unit`, `api`, `component`, `browser E2E`, `external integration`, `performance`, `manual`), runner (`JUnit`, `Vitest`, `Playwright`, `Gatling`), wiring (`be`, `be_stub`, empty), dependency (`postgres`, `redis`, `rabbitmq`, `object_storage`, `media_worker`, space-separated, empty for none; H2 is not one), environment (`PR CI`, `local`, `ephemeral stack`, `staging`), tags (`@smoke`, `@mutate`, `@multi_instance`). Add a new `stub` or `dependency` value to the taxonomy's table instead of inventing a wiring value.
- A Playwright test that successfully writes app data is `@mutate`: give its describe `{ tag: "@mutate" }` and call `skipUnlessMutationAllowed()` from `e2e/helpers/gates.ts`. It runs only on an ephemeral stack, never against the shared local database, PR CI or staging. A test needing several backend instances is `@multi_instance` with `skipUnlessMultiInstance()`. Writes caused only by viewing (login session, read cursor) don't count.
- Tags are for Playwright only. `FooTest` / `FooIntegrationTest` decide Surefire vs Failsafe, not the test level.
- When a test is added for a feature that has a matrix (`docs/testing/features/<feature>/matrix.csv`), update its row (`test_id`, `automation_status`). Don't mark a row `done` from a weaker substitute.
- Prefer several short tests (`it`, `@Test`) over one large test that checks many cases in sequence: each one reads on its own, fails on its own and needs no cleanup between cases. Share setup through helpers or `beforeEach`, not by chaining cases.
- A test for a matrix row names the row id: a `describe("MSG-031 <row title>")` in Vitest and Playwright, a `msg031_` method prefix in JUnit. Split it into one test per step or step group, and write the row's preconditions, steps and expected result as comments in the tests (`// Step 1. …`, `// Expected: …`). Say in a comment which steps another runner covers, and keep checks that are not a row outside the row's `describe`.
- For a new feature, write its matrix and then its `plan.md` (from `docs/testing/plan-template.md`) and get the plan reviewed before writing tests; see "Adding a feature" in `docs/testing/README.md`. A bug fix or a single new scenario needs only a matrix row.
