# Commits

Every commit you create (including `--allow-empty`) ends with a blank line, then a final line holding only the display name of the model running the current session, e.g. `Claude Sonnet 5.5`. Use a subagent's name only if the user delegated the commit to it. If the model is unknown, ask before committing.

Write the subject as `type(scope): summary` (`feat`, `fix`, `docs`, …). When the change belongs to a record in `docs/records/`, put its number before the summary: `type(scope): t-NN summary` for `tasks/`, `type(scope): b-NN summary` for `bugs/`, with `NN` as in the filename (e.g. `fix(messages): b-42 …`). Don't use the old `F-NN` prefix. A commit that adds a record also includes its row in `docs/records/README.md`.
