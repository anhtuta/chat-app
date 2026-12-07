# Commits

Every commit you create (including `--allow-empty`) ends with a blank line, then a final line holding only the display name of the model running the current session, e.g. `Claude Sonnet 5.5`. Use a subagent's name only if the user delegated the commit to it. If the model is unknown, ask before committing.

Otherwise follow repo conventions for the subject (`fix(scope): …`, `feat: …`, `F-3: …`).
