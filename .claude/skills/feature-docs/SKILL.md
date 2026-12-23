---
name: feature-docs
description: >-
  Create or update the feature, optimization or bug record under docs/records/. Use when the
  user asks for docs, or when a change alters behavior, API, data flow, config,
  UX or operations of a feature whose doc is already in the conversation.
---

# Feature docs

One markdown file per feature, optimization or fix in `docs/records/tasks/` (features, optimizations, explainers, tooling) or `docs/records/bugs/` (bugs and race fixes), named `NN_FEATURE_NAME.md` (e.g. `01_AUTH_LOGIN_FLOW.md`), using the next free number across both folders. Put a `> Status: …` line under the title (`draft`, `in progress`, `done` or `superseded`) and keep it current. Update the existing file if there is one. Add sections as needed; skip optional ones that don't apply. Diagrams, logs and screenshots go in `docs/records/diagram/`, `logs/` and `photo/`, prefixed with the record number.

When you add a record, add its row to `docs/records/README.md`. When the change alters how a feature works today, also update its file in `docs/features/` (if that file exists) and link the record there.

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

## Bug fix

1. Current Problem (cause, related code)
2. Examples (status quo, before the fix), and how the bug was confirmed
3. Possible Solutions
4. Implementation details
5. Examples (after the fix): the same scenario as in 2 where possible, plus the cases the fix must keep working
6. Related or Known limit (optional)

## Possible Solutions format

For each solution: how it works, pros, cons, and optionally "Recommended: Yes/No" (if No, when you would use it).

## Implementation details format

While planning, list the phases concisely (e.g. "Phase 1 - Service Scaffold"). After implementing one, append **Done** to its title and add:

- What changed (required)
- Why (optional)
- Rollout, migration or backward-compatibility notes (if applicable)
