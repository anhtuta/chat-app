# Agent commits — model suffix

Whenever the **agent** runs `git commit` (including `git commit --allow-empty`), the message must end with the **display name of the model committing the work** — the model running the **current** agent session, not a subagent unless the user explicitly delegated commits to one.

This applies alongside existing commit rules (concise messages, HEREDOC, no amend unless allowed, repo prefixes like `F-N` when documented).

## Format

1. Subject line — repo conventions (e.g. `fix(scope): …`, `feat: …`, `F-3: …`).
2. Optional body lines for context.
3. Blank line before the model line when there is a subject or body above it.
4. **Final line:** model display name only (no `Model:` prefix unless the repo already uses that).

## Display name

Human-readable product name as the user names models — e.g. `Grok 4.7 High`, `GPT-6.2 SOL High`, `Composer 2.5`. Preserve version numbers and family tokens (GPT, SOL, Claude, Grok, etc.); title-case words after those tokens.

If the session model identity is unknown, ask the user which name to append; do not commit without the final line.

## Example

```bash
git commit -m "$(cat <<'EOF'
fix(auth): validate token expiry before refresh

Composer 2.5
EOF
)"
```

## Do not

- Omit the model suffix on agent-created commits.
- Use a subagent or wrong model name unless the user specified which model made the commit.
