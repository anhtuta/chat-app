# Changing the Theme Resets the Open Chat

> Status: done (DEBT-028 in [technical-debt.md](../../technical-debt.md))

## Current Problem

`App.tsx` defined the login guard `RequireAuth` inside `AppRoutes`. A theme change re-renders `AppRoutes`, which created a new `RequireAuth` function. React treats that as a different component, so it removed the whole chat page and built a new one.

The page lost everything it held: the text being typed, selected files, older messages already loaded, and the scroll position. Uploads in progress were canceled.

## Examples (status quo, before the fix)

1. Alice scrolls up through old messages and types half a message.
2. She picks another theme. The message is gone, and the chat loads again from the newest page.

Confirmed with a test (MSG-036) that fails on the old code.

## Possible Solutions

### 1. Define the guard at module scope

- How it works: `RequireAuth` becomes a normal component that gets `isAuth` as a prop.
- Pros: its type never changes, so React keeps the page.
- Cons: none.
- Recommended: Yes

## Implementation details

### Phase 1 - Move the guard - **Done**

- `RequireAuth` is at module scope in `App.tsx`. The redirect to the login page is unchanged.

## Examples (after the fix)

1. Alice changes the theme with half a message typed. The colors change, and the message and her place in the chat stay.
2. A signed-out visitor who opens a group page still goes to the login page first.

Tests: MSG-036 in the [messaging matrix](../../testing/features/messaging/matrix.csv).
