---
paths:
  - "**/*.java"
---

# Java conventions

**Packages**

| Package | Use for |
| --- | --- |
| `entity` | JPA entities (DB table mapping) |
| `dto` | Controller request/response objects |
| `model` | Service-layer data records/classes |
| `constant` | All enums and shared constants |
| `util` | Stateless, side-effect-free static helpers (no instance fields, private constructor) |

Enums go only in `constant`. No `domain` package. Behavior, including injected `@Singleton` collaborators, belongs in `service` or a feature package (`job`, `storage`).

**Javadocs** on every type and non-boilerplate method you create or modify, including test classes and test methods. Skip constructors, getters, setters, `toString`, `equals`, `hashCode` unless non-obvious. Keep them short for obvious code.

**Member order** for new members (don't reorder existing ones unless asked):

- Visibility: `public`, `protected`, package-private, `private`.
- Within each, for fields, constructors and methods: `static`, `@Override`, other annotations, unannotated.
- Nested types go last, ordered the same way inside.
