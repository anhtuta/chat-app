---
paths:
  - "chat-app-frontend/**/*.{js,jsx,ts,tsx}"
---

# React Component Wrapper

Every React component's returned JSX must have a single root `<div>` with `className="{kebab-case-name}-wrapper"`.

- Derive the class from the component name: `ChatArea` → `chat-area-wrapper`, `ChatPage` → `chat-page-wrapper`.
- Put all component markup inside this wrapper.

```jsx
function ChatArea() {
  return (
    <div className="chat-area-wrapper">
      {/* component content */}
    </div>
  );
}
```
