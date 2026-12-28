# Replace MUI with Base UI and Tailwind CSS

> Status: in progress (phase 1, the trial, is done; the join page and icons are next)

## Current Problem

The app has its own design ([55](./55_FRONTEND_UI_REDESIGN.md)), but MUI brings its own look, so most styling work is overriding MUI:

- About 45 CSS selectors target `.Mui*` classes, and `buildTheme` in `src/theme/tokens.ts` overrides seven components.
- Custom CSS often loses to MUI's injected styles. [17](./17_MUI_STYLING_OVERRIDE_OPTIMIZATION.md) describes this problem.
- Each new element needs its own class name and a rule in a CSS file (about 2,100 lines of CSS today).

Goal: components without a default look, and no custom class for each element.

## Examples (before)

To change the border of a focused input, the CSS has to know MUI's class names and beat its specificity:

```css
.auth-field-wrapper .MuiOutlinedInput-root.Mui-focused:not(.Mui-error) {
  box-shadow: 0 0 0 3px var(--color-focus-ring);
}
```

## Possible Solutions

### 1. Keep MUI and standardize the overrides

- How it works: the plan in [17](./17_MUI_STYLING_OVERRIDE_OPTIMIZATION.md): theme overrides, `sx` helpers and `slotProps`.
- Pros: no migration.
- Cons: still starts from MUI's look, and still needs overrides.
- Recommended: No. It would be the choice if the MUI look were acceptable.

### 2. Headless UI + Tailwind

- How it works: Headless UI handles behavior (focus, keyboard, ARIA) and Tailwind handles the look.
- Pros: small and simple API; covers the dialogs, menus, tabs, popovers and selects used today.
- Cons: no progress bar, tooltip or toast.
- Recommended: No. Good when only the basic components are needed.

### 3. Base UI + Tailwind

- How it works: the same split, with Base UI for behavior.
- Pros: wider set of components, including form fields with label and error wiring, progress, tooltip and toast.
- Cons: more parts to put together per component.
- Recommended: Yes.

An unstyled library alone is not enough: without Tailwind, every element would need more custom CSS than today.

## High level Architecture/Design

```text
src/theme/tokens.ts      six presets, set as --color-* on <html> at runtime
        |
src/index.css @theme     the same --color-* names become utilities (bg-surface, text-link)
        |
src/components/ui/       one styled component per kind of element (Base UI + Tailwind)
        |
pages and features       use the ui components, plus a few layout utilities
```

Rules that follow from it:

- **Style each kind of element once.** The components in `components/ui/` take no `className`. A new look is a new variant there.
- **No wrapper div in `components/ui/`.** They return the element itself, unlike other components (`.claude/rules/react.md`), so that Base UI can attach menus and dialogs to it.
- **Only project colors.** `--color-*: initial` removes Tailwind's palette, so `bg-red-500` does not exist.
- **Convert a component fully.** Tailwind's utilities are in a CSS layer, so MUI's styles and the old CSS files always beat them.
- **`dark:` follows the selected theme**, through `data-theme-mode` on `<html>`, not the operating system.

## Implementation details

### Phase 1 - Trial: setup, login and register - **Done**

What changed:

- Added `@base-ui/react`, `tailwindcss` and `@tailwindcss/vite`.
- `index.css`: the Forest colors moved from `:root` to `@theme static`. Tailwind's reset (preflight) is left out while MUI is in use, because it would restyle the MUI screens.
- `App.css`: the `*` margin and padding reset moved into `@layer base`. Outside a layer it would beat every `m-*` and `p-*` utility.
- New `Button`, `TextField`, `Spinner` and `Alert` in `components/ui/`. No screen uses `Alert` yet; both auth pages show errors under the field. The Join page (phase 2) is the first to need it.
- Login, Register, `AuthLayout` and `AuthField` use them. `AuthField.css` and `AuthLayout.css` are gone.

The look was kept on purpose, so that a difference in the screenshots means a regression. Remaining differences: text moves by one or two pixels, the "Show" button sits slightly further right, and the submit button has no shadow or ripple.

`AuthLayout` still uses one MUI icon until an icon library is chosen.

Checks: frontend tests, lint, typecheck and `login.spec.ts` pass. The chat, account menu, create group, group details and join screens were compared pixel by pixel with the old build in Forest and Dark Purple. They are identical, except for 8 pixels on the Forest chat screen.

JavaScript grew from 686 kB to 710 kB (minified) and CSS from 48 kB to 58 kB, because both libraries ship until phase 5.

| Screen | Before | After |
|--------|--------|-------|
| Login | ![](../photo/61_1_login_before.png) | ![](../photo/61_1_login_after.png) |
| Register | ![](../photo/61_1_register_before.png) | ![](../photo/61_1_register_after.png) |
| Login, Dark Purple | ![](../photo/61_1_darkPurple_login_before.png) | ![](../photo/61_1_darkPurple_login_after.png) |
| Register, Dark Purple | ![](../photo/61_1_darkPurple_register_before.png) | ![](../photo/61_1_darkPurple_register_after.png) |

### Phase 2 - Join page and icons

Choose an icon library (16 MUI icons are in use), then convert the Join page.

### Phase 3 - Dialogs and group details

Add `Dialog`, `Menu`, `Select`, `Tabs` and `Checkbox`. Base UI's popups render in a portal, so check their stacking next to MUI's.

### Phase 4 - Sidebar and chat area

### Phase 5 - Remove MUI

Remove MUI, Emotion and `muiTheme`, turn on Tailwind's preflight, and update `docs/architecture.md`, `.claude/rules/react.md` and the status of record 17.

## Examples (after)

The same focus style, in `components/ui/TextField.tsx`, for every text field:

```text
focus-within:border-primary focus-within:ring-3 focus-within:ring-focus-ring
```
