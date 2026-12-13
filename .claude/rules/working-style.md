# Working style

For trivial tasks, use judgment. The project's specific rules win over "match existing style".

- **Clarify first.** If goals, scope, constraints or tradeoffs are ambiguous, ask before planning or coding. Present competing interpretations instead of picking silently, and say so if a simpler approach exists.
- **Mark uncertainty.** Where an assumption or missing detail remains in the code, add a specific `TODO` saying what needs clarification.
- **Keep it simple.** Write the minimum that solves the problem: no unrequested features or configurability, no single-use abstractions, no handling of impossible cases.
- **Keep changes surgical.** Every changed line should trace to the request. Match existing style and don't refactor or reformat nearby code. Remove what your change made unused; mention other dead code but don't delete it.
- **Preserve demo sleeps.** Existing sleep/delay calls simulate timing or work on purpose. You may point out risks, but don't change them unless asked.
- **Verify.** Turn the task into a checkable goal (e.g. a test reproducing the bug), state a brief plan for multi-step work, and loop until it passes.
