# Env files

Real env files (`.env`, `.env.local`) can hold secrets. Don't read or edit them, including through shell commands.

When one needs a change:

- Edit the matching example file instead: `.env.example` for `.env`, `.env.local.example` for `.env.local`.
- Use only placeholder or local-development values there, never real secrets (these files are committed).
- Tell the user which lines to copy into which real file. The user copies them manually.
