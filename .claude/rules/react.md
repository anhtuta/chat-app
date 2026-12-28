---
paths:
  - "chat-app-frontend/**/*.{js,jsx,ts,tsx}"
---

# React conventions

**Wrapper:** every component returns a single root `<div>` with `className="{kebab-case-name}-wrapper"` (`ChatArea` → `chat-area-wrapper`), even if nearby files omit it. Components in `src/components/ui/` are the exception: they return the styled element itself, with no wrapper `<div>` or class, so that Base UI can attach menus and dialogs to it.

**Colocate state** in the lowest component that owns it, especially fast-changing state (inputs, hover, toggles), so siblings don't re-render.

- Parent only needs the value on submit: child owns it and passes it to a callback (e.g. the composer owns draft text, not `ChatArea`).
- Parent must reset it: use `key` or a reset prop.
- Lift to a parent, context or store only when siblings need the live value.
- `React.memo`, `useCallback`, `useMemo` and split contexts supplement colocation; they don't replace it.

**Titles:** icon-only controls always need `title` (preferably with a matching `aria-label`), as do controls whose visible text doesn't make the action clear. Use short action phrases ("Add member"). Don't add a conflicting `title` where a MUI `Tooltip` already says it.
