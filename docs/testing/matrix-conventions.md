# Traceability matrix conventions

A traceability matrix maps a feature's scenarios to the tests that cover them.
Terms are defined in the [test taxonomy](./test-taxonomy.md).

## Files

- One CSV per feature: `docs/testing/matrix/<feature>.csv`, with `<feature>`
  named after its `docs/features/*.md` file (e.g.
  `group-roles-and-permissions.csv`).
- Rows are written by dev from the feature doc. There is no imported test-case
  CSV and no generator: edit the matrix by hand.
- Dev owns the matrix. Deviations from the feature doc go in `notes`.

## Columns

`id`, `title`, `feature`, `priority`, `test_level`, `runner`, `wiring`, `stub`,
`environment`, `tags`, `test_id`, `automation_status`, `notes`

| Column | Values |
|---|---|
| `id` | Feature prefix + 3-digit number, e.g. `GRP-001`. Never reused, even after a row is deleted. |
| `title` | The scenario and its expected result, in one line. |
| `feature` | The `docs/features/` file name without `.md`. |
| `priority` | `P0` (core flow or security), `P1`, `P2`. |
| `test_level` | `unit`, `api`, `component`, `browser E2E`, `external integration`, `performance`, `manual` |
| `runner` | `JUnit`, `Vitest`, `Playwright`, `Gatling`; empty for `manual` |
| `wiring` | `be`, `be_stub`; empty without a browser |
| `stub` | A value from the [stub table](./test-taxonomy.md#wiring); empty unless `be_stub` |
| `environment` | `PR CI`, `local`, `ephemeral stack`, `staging` |
| `tags` | `@smoke`, `@mutate`, `@multi_instance` |
| `test_id` | `ClassName#method` for JUnit, `file.spec.ts > test title` for Playwright and Vitest, simulation class for Gatling |
| `automation_status` | See below |
| `notes` | Anything else: why a level was chosen, known gaps, manual steps |

### Multiple levels in one row

When a row is covered at more than one level, `test_level`, `runner`, `wiring`,
`stub`, `environment`, `tags` and `test_id` hold pipe-separated tokens aligned
by position, e.g. `api|browser E2E` with `JUnit|Playwright`.

- An empty token keeps its position: with `test_level` `api|browser E2E`,
  `wiring` is `|be` because the `api` token has no browser.
- Collapse a column whose tokens are all identical: `PR CI|PR CI` → `PR CI`.
- One test may cover several rows when their expected results are the same.

## `automation_status`

| Value | Meaning |
|---|---|
| `planned` | In scope; no test mapped yet |
| `partial` | Related tests exist, but an assertion, a level or the `test_id` is missing |
| `done` | Every expected result is asserted at every listed runner / wiring token |
| `manual_only` | Verified by a person; no automation planned |

Rules for `done`:

- A weaker substitute does not count: an `api` test does not make a row `done`
  when its `runner` includes `Playwright`.
- A `@mutate` row is `done` only after a green ephemeral-stack run.
- Target: 100% of `P0` rows `done`.

## Example rows

```csv
id,title,feature,priority,test_level,runner,wiring,stub,environment,tags,test_id,automation_status,notes
AUTH-001,Login with a seed account lands on public chat,authentication,P0,browser E2E,Playwright,be,,PR CI,@smoke,login.spec.ts > logs in with seed account and lands on public chat,partial,The @smoke tag is added in Phase 2
MSG-001,Sent message appears in public chat,messaging,P0,browser E2E,Playwright,be,,ephemeral stack,@mutate,chat.spec.ts > sends a message in public chat,partial,Needs the @mutate gate and an ephemeral-stack run (Phases 2-3)
SIDE-001,Group summary keeps the newest message under parallel writes,sidebar-and-unread,P0,api,JUnit,,,PR CI,,MessageServiceIntegrationTest#saveGroupMessage_keepsGroupSummaryOnNewestMessageUnderParallelWrites,done,
```
