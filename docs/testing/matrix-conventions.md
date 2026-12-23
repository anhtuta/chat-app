# Traceability matrix conventions

A traceability matrix maps a feature's scenarios to the tests that cover them.
Terms are defined in the [test taxonomy](./test-taxonomy.md).

## Files

- One CSV per feature: `docs/testing/features/<feature>/matrix.csv`, with
  `<feature>` named after its `docs/features/*.md` file (e.g.
  `group-roles-and-permissions`).
- `plan.md` in the same folder says how the missing tests get written. Row
  statuses live only in the matrix.
- Rows are written by dev from the feature doc. There is no imported test-case
  CSV and no generator: edit the matrix by hand.
- Dev owns the matrix. Deviations from the feature doc go in `notes`.

## Columns

`id`, `title`, `preconditions`, `steps`, `expected_result`, `feature`,
`priority`, `test_level`, `runner`, `wiring`, `stub`, `dependency`, `environment`, `tags`, `test_id`,
`automation_status`, `notes`

| Column | Values |
|---|---|
| `id` | Feature prefix + 3-digit number, e.g. `GRP-001`. Never reused, even after a row is deleted. |
| `title` | The scenario, in one line. |
| `preconditions` | State that must exist before step 1: accounts, roles, data. Empty if none. See [below](#preconditions-steps-and-expected_result). |
| `steps` | Numbered actions. See [below](#preconditions-steps-and-expected_result). |
| `expected_result` | What must be true after the steps. See [below](#preconditions-steps-and-expected_result). |
| `feature` | The `docs/features/` file name without `.md`. |
| `priority` | `P0` (core flow or security), `P1`, `P2`. |
| `test_level` | `unit`, `api`, `component`, `browser E2E`, `external integration`, `performance`, `manual` |
| `runner` | `JUnit`, `Vitest`, `Playwright`, `Gatling`; empty for `manual` |
| `wiring` | `be`, `be_stub`; empty without a browser |
| `stub` | A value from the [stub table](./test-taxonomy.md#wiring); empty unless `be_stub` |
| `dependency` | Values from the [dependency table](./test-taxonomy.md#dependencies), separated by a space; at least one for `external integration`, otherwise usually empty |
| `environment` | `PR CI`, `local`, `ephemeral stack`, `staging` |
| `tags` | `@smoke`, `@mutate`, `@multi_instance` |
| `test_id` | `ClassName#method` for JUnit, `file.spec.ts > test title` for Playwright and Vitest, simulation class for Gatling |
| `automation_status` | See below |
| `notes` | Anything else: why a level was chosen, known gaps |

### `preconditions`, `steps` and `expected_result`

- `steps` and `expected_result` are required for every row, including `planned`
  ones.
- Put setup in `preconditions`, not in `steps`: `User A is a group admin; user B
  is banned`. Separate several conditions with semicolons.
- Number the items and keep each cell on one line: `1. Open /login 2. Log in`.
  Number `expected_result` only when there is more than one result; its numbers
  don't need to match the step numbers.
- Describe behavior, not test code: no selectors or method names. A person must
  be able to follow the steps of a `manual` row as written.
- Write them once per row, not per level: they are never pipe-separated. If two
  levels need different expected results, use two rows.
- Put a cell that contains a comma in double quotes, and double any quote inside
  it (`""`).

### Multiple levels in one row

When a row is covered at more than one level, `test_level`, `runner`, `wiring`,
`stub`, `dependency`, `environment`, `tags` and `test_id` hold pipe-separated tokens aligned
by position, e.g. `api|browser E2E` with `JUnit|Playwright`.

- An empty token keeps its position: with `test_level` `api|browser E2E`,
  `wiring` is `|be` because the `api` token has no browser.
- Collapse a column whose tokens are all identical: `PR CI|PR CI` → `PR CI`.
- One test may cover several rows when their expected results are the same.
- When one level needs several tests, separate them with a semicolon inside the
  token: `FooTest#a; FooTest#b`. Separate several tags or dependencies with a
  space: `@mutate @multi_instance`, `object_storage media_worker`.
- `test_id` stays empty while a row is `planned`.

## `automation_status`

| Value | Meaning |
|---|---|
| `planned` | In scope; no test mapped yet |
| `partial` | Related tests exist, but an assertion, a level or the `test_id` is missing |
| `done` | Every result in `expected_result` is asserted at every listed runner / wiring token |
| `manual_only` | Verified by a person; no automation planned |

Rules for `done`:

- A weaker substitute does not count: an `api` test does not make a row `done`
  when its `runner` includes `Playwright`.
- A `@mutate` row is `done` only after a green ephemeral-stack run.
- Target: 100% of `P0` rows `done`.

## Example rows

The [group-roles-and-permissions
matrix](./features/group-roles-and-permissions/matrix.csv) is the reference. Short examples of other features:

```csv
id,title,preconditions,steps,expected_result,feature,priority,test_level,runner,wiring,stub,dependency,environment,tags,test_id,automation_status,notes
AUTH-001,Login with a seed account,Seed users exist; not logged in,1. Open /login 2. Enter a seed username and password 3. Click Login,1. The URL is /group/public 2. The WebSocket is connected 3. The Public Chat heading is visible,authentication,P0,browser E2E,Playwright,be,,,PR CI,@smoke,login.spec.ts > logs in with seed account and lands on public chat,done,
MSG-001,Send a message in public chat,Logged in as a seed user,1. Open /group/public 2. Type a unique message 3. Click Send,The message appears in the chat,messaging,P0,browser E2E,Playwright,be,,,ephemeral stack,@mutate,chat.spec.ts > sends a message in public chat,partial,Needs a green ephemeral-stack run (Phase 3)
SIDE-001,Group summary under parallel writes,A group and two users exist,1. Send 6 messages to the group in parallel from both users,"1. All 6 messages are saved 2. The group summary shows the content, sender and time of the newest message",sidebar-and-unread,P0,api,JUnit,,,,PR CI,,MessageServiceIntegrationTest#saveGroupMessage_keepsGroupSummaryOnNewestMessageUnderParallelWrites,done,
```
