---
name: feature-docs
description: >-
  Create or update the feature or optimization doc under docs/. Use when the
  user asks for docs, or when a change alters behavior, API, data flow, config,
  UX or operations of a feature whose doc is already in the conversation.
---

# Feature docs

One markdown file per feature in `docs/`, named `NN_FEATURE_NAME.md` (e.g. `01_AUTH_LOGIN_FLOW.md`). Update the existing file if there is one. Add sections as needed; skip optional ones that don't apply.

## New feature

1. Intro (a few sentences)
2. Functional Requirements
3. Non-Functional Requirements
4. Use cases
5. Possible Solutions (only for difficult or important parts, one "How to implement X?" subsection each)
6. High level Architecture/Design
   - Component, flow or sequence diagram
   - Core entities/models and relationships
   - API Draft, aligned with the use cases
7. Implementation details
8. Future Higher-Scale Path

## Optimization of an existing feature

1. Current Problem
2. Examples (status quo, before the fix)
3. Possible Solutions
4. High level Architecture/Design (optional, with diagram)
5. Implementation details
6. Examples (after the fix)
7. Lesson (look back here)
8. Future Higher-Scale Path

## Possible Solutions format

For each solution: how it works, pros, cons, and optionally "Recommended: Yes/No" (if No, when you would use it).

## Implementation details format

While planning, list the phases concisely (e.g. "Phase 1 - Service Scaffold"). After implementing one, append **Done** to its title and add:

- What changed (required)
- Why (optional)
- Rollout, migration or backward-compatibility notes (if applicable)
