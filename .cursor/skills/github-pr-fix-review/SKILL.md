---
name: github-pr-fix-review
description: >-
  Implement GitHub PR review fixes in suggested order: one git commit per fix
  (or per thread when practical), each commit message ending with the
  session model display name, resolve each review thread on GitHub, then push.
  Use after github-pr-list-unresolved when the user gives a PR and asks to fix
  review comments. Requires local checkout on the PR head branch.
disable-model-invocation: true
---

# Fix GitHub PR review issues

Use **after** [github-pr-list-unresolved](../github-pr-list-unresolved/SKILL.md) when the user wants implementation. User provides the same PR reference; follow their fix order or the order from the list skill.

## Preconditions

1. Checkout **PR head branch** locally (`gh pr checkout <n> --repo owner/repo`).
2. Re-fetch unresolved threads (do not assume the list is still current):
   ```bash
   .cursor/skills/github-pr-list-unresolved/scripts/list-unresolved-threads.sh owner repo n
   ```
3. Map each thread `PRRT_…` id to a concrete code change.

## Commit messages (required)

Follow project rule [agent-commit-model-suffix](../../rules/agent-commit-model-suffix.instructions.mdc): every commit this skill creates — including `--allow-empty` — ends with the session model display name after the `fix(scope): …` / `style:` subject (and optional body).

## Per-fix loop (required)

For **each** item in fix order:

1. **Implement** only what that thread (or grouped threads from one commit) requires. Match project style; run scoped checks if the repo documents them (e.g. dashboard `bun check` for frontend).
2. **Commit** — exactly **one commit per fix** (one thread, or a tight group the reviewer would accept as one commit). User git rules: no amend unless allowed. Message: `fix(scope): …` (or appropriate type) referencing PR context, then blank line, then session model display name per [Commit messages (required)](#commit-messages-required).
3. **Resolve thread** on GitHub immediately after that commit:
   ```bash
   .cursor/skills/github-pr-fix-review/scripts/resolve-review-thread.sh PRRT_...
   ```
   Verify `true`. If already fixed with **no code change**, `git commit --allow-empty` with explanation and the same model suffix is acceptable, then resolve.

4. Do **not** batch-resolve all threads at the end without matching commits.

## Resolve thread (GraphQL)

```bash
.cursor/skills/github-pr-fix-review/scripts/resolve-review-thread.sh <thread_id>
```

Never resolve a thread without a commit (or documented empty commit) that addresses it.

## Push

After all fixes: `git push origin <head-branch>`. Push only when the user rule allows (default: after local commits are done; user may say “don’t push”).

## Grouping rules

| Case | Commits |
| --- | --- |
| One thread, one file | 1:1 |
| Several threads, same root cause in one file | One commit OK if user asked for speed; prefer 1:1 when user said “one commit per fix” |
| Outdated thread, already on branch | `--allow-empty` + resolve |
| Nit + prettier across many files | Single `style:` commit OK if one review “must fix” listed all files |

Default: **one commit per numbered item** in the suggested fix order from the list skill.

## Verification

- Re-run list script → **0 unresolved** (or report stragglers).
- Summarize: commit SHAs, threads resolved, whether pushed.
- If CI skill exists for the repo (e.g. `dashboard-ci-lint`), run frontend/backend check when e2e or UI changed.

## Do not

- Use this skill for **listing only** (use list skill).
- Create commits **without** the session model name as the final line of the message.
- Resolve threads without addressing the comment (except outdated + empty commit with reason).
- Squash all PR fixes into one commit unless the user overrides.

## Reference

- [scripts/resolve-review-thread.sh](scripts/resolve-review-thread.sh)