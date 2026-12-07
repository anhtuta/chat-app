---
name: github-pr-list-unresolved
description: >-
  List unresolved GitHub PR review comments and suggest fix order only.
  Use when the user gives a PR URL/number and wants open review threads,
  triage, or a fix plan — not implementation. Do not edit code, commit, or
  resolve threads unless the user explicitly switches to a fix workflow.
disable-model-invocation: true
---

# List unresolved PR review issues

Read-only triage. The user supplies the PR (URL or `owner/repo#number`). **Do not** change the codebase, commit, push, or mark threads resolved.

## Parse the PR

| Input | Action |
| --- | --- |
| `https://github.com/{owner}/{repo}/pull/{n}` | Use `owner`, `repo`, `n` |
| `{owner}/{repo}#{n}` or `{n}` on known repo | Same |
| Ambiguous repo | `gh repo view --json nameWithOwner` from the git root, or ask once |

Prefer **`gh`** (user rule). Network required.

## Collect unresolved items

1. **Inline review threads** (primary):
   ```bash
   .claude/skills/github-pr-list-unresolved/scripts/list-unresolved-threads.sh <owner> <repo> <pr_number>
   ```
   Or GraphQL: `reviewThreads` where `isResolved == false`.

2. **Optional context** (do not treat as a second issue list unless no inline threads):
   - `gh pr view <n> --repo owner/repo --comments` for top-level review summary
   - Open PR review bodies without a thread

3. **Include per thread:** path, line (if any), `isOutdated`, severity if stated in body (Critical / Major / Minor / Nit), first comment summary, thread id (`PRRT_…`) for the fix skill.

4. **Ignore** resolved threads. Note outdated threads; fixes may already exist on the branch.

## Suggested fix order

Sort for merge safety and fewer flakes:

1. **Critical / Must fix** — broken tests, wrong roles/locators, security
2. **Major** — flaky or false-negative assertions, coupling to implementation detail
3. **Minor** — constants, helpers, DRY with i18n, unused imports
4. **Nit** — redundancy, comment style, trailing newlines (often one prettier commit)
5. **Outdated / already fixed on branch** — list separately; suggest “push + resolve only”

Group threads that touch the **same file** into one work item when ordering, but **list each thread** in the output.

## Output format (required)

```markdown
# PR — unresolved review issues

**PR:** [title](url) · `base` ← `head`

## Unresolved inline threads ({count})

| # | Severity | File | Line | Outdated | Summary |
| --- | --- | --- | --- | --- | --- |
| 1 | Critical | `path` | 51 | no | … |

Thread IDs (for fix skill): `PRRT_…`

## Top-level review notes (if any)

- …

## Suggested fix order

1. …
2. …

## Already likely fixed locally

- … (if branch ahead of review snapshot)

## Out of scope for this skill

No code edits, commits, pushes, or `resolveReviewThread`.
```

## Constraints

- **No** `git commit`, file edits, `git push`, or resolving threads.
- **No** auto-starting the fix skill; tell the user to invoke **github-pr-fix-review** when ready.
- If GraphQL returns 0 unresolved, say so and mention CI/check failures only if the user asked.

## Reference

- Helper: [scripts/list-unresolved-threads.sh](scripts/list-unresolved-threads.sh)