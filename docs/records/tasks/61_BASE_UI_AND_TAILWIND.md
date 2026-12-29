# Replace MUI with Base UI and Tailwind CSS

> Status: done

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
- **Only `components/ui/` imports Base UI.** Pages and features use the ui components instead. ESLint reports an error for a direct `@base-ui/react` import anywhere else in `src/`.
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
- New `Button`, `TextField`, `Spinner` and `Alert` in `components/ui/`. The auth pages show errors under the field, so `Alert` is first used on the Join page (phase 2).
- Login, Register, `AuthLayout` and `AuthField` use them. `AuthField.css` and `AuthLayout.css` are gone.

The look was kept on purpose, so that a difference in the screenshots means a regression. Remaining differences: text moves by one or two pixels, the "Show" button sits slightly further right, and the submit button has no shadow or ripple.

`AuthLayout` kept one MUI icon until phase 2.

Checks: frontend tests, lint, typecheck and `login.spec.ts` pass. The chat, account menu, create group, group details and join screens were compared pixel by pixel with the old build in Forest and Dark Purple. They are identical, except for 8 pixels on the Forest chat screen.

JavaScript grew from 686 kB to 710 kB (minified) and CSS from 48 kB to 58 kB, because both libraries ship until phase 5.

| Screen | Before | After |
|--------|--------|-------|
| Login | ![](../photo/61_1_login_before.png) | ![](../photo/61_1_login_after.png) |
| Register | ![](../photo/61_1_register_before.png) | ![](../photo/61_1_register_after.png) |
| Login, Dark Purple | ![](../photo/61_1_darkPurple_login_before.png) | ![](../photo/61_1_darkPurple_login_after.png) |
| Register, Dark Purple | ![](../photo/61_1_darkPurple_register_before.png) | ![](../photo/61_1_darkPurple_register_after.png) |

### Phase 2 - Join page and icons - **Done**

What changed:

- `lucide-react` replaces `@mui/icons-material` on every screen. Icons keep the size they had; their lines are a little different.
- The Join page, `InvitePreviewCard` and `JoinTokenForm` use the ui components. `JoinGroupPage.css` is gone.
- `Button` has an `outlined` variant and a `size`. `TextField` can hide its label (`isLabelHidden`) and takes a `placeholder`. `Spinner` takes a `label`.
- New `Card`, and `ButtonLink` for links that look like buttons. Base UI's `Button` would announce a link as a button, so `ButtonLink` is a router `Link` with the same classes.
- `e2e/scripts/screenshot.ts` has a new `image-preview` screen with stubbed images.

`InitialsAvatar` keeps its CSS file until phase 4, because the sidebar and the chat use it too. Its CSS is outside Tailwind's layers, so the invite card needs one `!` utility to enlarge its text.

Visible differences on the Join page: the token field is 4 px taller, the loading spinner is smaller (24 px instead of 40 px), and error messages have no icon.

Checks: frontend tests, lint, typecheck, build and `login.spec.ts` pass. The expired, failed, loading, full and narrow-screen states were checked in a browser with stubbed invites. `group-join.spec.ts` was not run: it is `@mutate` and needs an ephemeral stack.

JavaScript is now 715 kB (710 kB after phase 1).

| Screen | Before | After |
|--------|--------|-------|
| Login | ![](../photo/61_2_login_before.png) | ![](../photo/61_2_login_after.png) |
| Join | ![](../photo/61_2_join_before.png) | ![](../photo/61_2_join_after.png) |
| Invite | ![](../photo/61_2_join-invite_before.png) | ![](../photo/61_2_join-invite_after.png) |
| Full group | ![](../photo/61_2_join-full_before.png) | ![](../photo/61_2_join-full_after.png) |
| Join, Dark Purple | ![](../photo/61_2_darkPurple_join_before.png) | ![](../photo/61_2_darkPurple_join_after.png) |
| Invite, Dark Purple | ![](../photo/61_2_darkPurple_join-invite_before.png) | ![](../photo/61_2_darkPurple_join-invite_after.png) |
| Full group, Dark Purple | ![](../photo/61_2_darkPurple_join-full_before.png) | ![](../photo/61_2_darkPurple_join-full_after.png) |
| Chat | ![](../photo/61_2_chat_before.png) | ![](../photo/61_2_chat_after.png) |
| Account menu | ![](../photo/61_2_account-menu_before.png) | ![](../photo/61_2_account-menu_after.png) |
| Create group | ![](../photo/61_2_create-group_before.png) | ![](../photo/61_2_create-group_after.png) |
| Group details | ![](../photo/61_2_group-details_before.png) | ![](../photo/61_2_group-details_after.png) |
| Members | ![](../photo/61_2_group-details-members_before.png) | ![](../photo/61_2_group-details-members_after.png) |
| Invite links | ![](../photo/61_2_group-details-links_before.png) | ![](../photo/61_2_group-details-links_after.png) |
| Image preview | ![](../photo/61_2_image-preview_before.png) | ![](../photo/61_2_image-preview_after.png) |

### Phase 3a - Create group and delete message - **Done**

What changed:

- New `Dialog`, `ConfirmDialog`, `IconButton`, `Checkbox` and `Chip` in `components/ui/`. `Button` has a `tone` (`primary` or `danger`), and its default variant is now called `filled`. `TextField` can be a text area that grows (`rows`), be optional or be disabled.
- Create group, the people list and the delete message dialog use them. `CreateGroupModal.css` and `PeopleCheckList.css` are gone. `MemberLimitField` holds the member limit rules for both places that ask for one.
- `Checkbox` is a native input in the theme's color. Create group shows a checkbox for every user, so it should stay light.
- `#root` has `isolation: isolate`, so Base UI's popups are above everything in the app without z-index values.

Dialogs opened from the group details panel wait for phase 3b. MUI's drawer pulls focus back to itself, so a Base UI dialog on top of it would not work.

The growing text area uses the CSS property `field-sizing`. Browsers without it keep the smallest height and scroll.

| Screen | Before | After |
|--------|--------|-------|
| Create group | ![](../photo/61_3_create-group_before.png) | ![](../photo/61_3_create-group_after.png) |
| Create group, Dark Purple | ![](../photo/61_3_darkPurple_create-group_before.png) | ![](../photo/61_3_darkPurple_create-group_after.png) |
| Delete message | ![](../photo/61_3_delete-message_before.png) | ![](../photo/61_3_delete-message_after.png) |
| Delete message, Dark Purple | ![](../photo/61_3_darkPurple_delete-message_before.png) | ![](../photo/61_3_darkPurple_delete-message_after.png) |

### Phase 3b - Group details panel - **Done**

What changed:

- New `SidePanel`, `Tabs`, `Menu`, `Select` and `HelpText` in `components/ui/`. The panel and every dialog opened from it use the ui components, and `GroupDetailsPanel.css` is gone.
- `PersonRow` and `EmptyNote` hold what the Members, Banned and Invite links tabs share.
- Tab panels stay mounted while hidden, as before: a new invite link's token is only in the links tab's state.
- In a group you lead or co-lead, 100 members mean 100 menus and 300 closed dialogs. Opening the Members tab takes about as long as with MUI (320 to 350 ms on the dev server, 300 to 430 ms before).

Visible differences: all confirm dialogs are 444 px wide (some were 600 px), Add people has a close button and an outlined Cancel, labels are above their fields instead of inside them, and fields are 4 px taller.

Checks: the existing component tests pass unchanged. In a browser, with every write request stubbed: Escape and a click outside close only the top layer, focus returns to the button that opened it, and a dialog stays open while its action runs. The `@mutate` specs (`group-roles.spec.ts`, `group-join.spec.ts` and parts of `chat.spec.ts`) were not run: they need an ephemeral stack.

JavaScript is now 848 kB (270 kB gzipped). This is the peak: MUI is still in the bundle until phase 5.

| Screen | Before | After |
|--------|--------|-------|
| Overview, Dark Purple | ![](../photo/61_3_darkPurple_group-details_before.png) | ![](../photo/61_3_darkPurple_group-details_after.png) |
| Members | ![](../photo/61_3_group-details-members_before.png) | ![](../photo/61_3_group-details-members_after.png) |
| Members, Dark Purple | ![](../photo/61_3_darkPurple_group-details-members_before.png) | ![](../photo/61_3_darkPurple_group-details-members_after.png) |
| Invite links | ![](../photo/61_3_group-details-links_before.png) | ![](../photo/61_3_group-details-links_after.png) |
| Invite links, Dark Purple | ![](../photo/61_3_darkPurple_group-details-links_before.png) | ![](../photo/61_3_darkPurple_group-details-links_after.png) |
| Member menu | ![](../photo/61_3_member-menu_before.png) | ![](../photo/61_3_member-menu_after.png) |
| Member menu, Dark Purple | ![](../photo/61_3_darkPurple_member-menu_before.png) | ![](../photo/61_3_darkPurple_member-menu_after.png) |
| Kick out | ![](../photo/61_3_kick-member_before.png) | ![](../photo/61_3_kick-member_after.png) |
| Kick out, Dark Purple | ![](../photo/61_3_darkPurple_kick-member_before.png) | ![](../photo/61_3_darkPurple_kick-member_after.png) |
| Ban | ![](../photo/61_3_ban-member_before.png) | ![](../photo/61_3_ban-member_after.png) |
| Ban, Dark Purple | ![](../photo/61_3_darkPurple_ban-member_before.png) | ![](../photo/61_3_darkPurple_ban-member_after.png) |
| Add people | ![](../photo/61_3_add-people_before.png) | ![](../photo/61_3_add-people_after.png) |
| Add people, Dark Purple | ![](../photo/61_3_darkPurple_add-people_before.png) | ![](../photo/61_3_darkPurple_add-people_after.png) |
| Leave group | ![](../photo/61_3_leave-group_before.png) | ![](../photo/61_3_leave-group_after.png) |
| Leave group, Dark Purple | ![](../photo/61_3_darkPurple_leave-group_before.png) | ![](../photo/61_3_darkPurple_leave-group_after.png) |

### Phase 4 - Sidebar and chat area - **Done**

What changed:

- The sidebar, the account menu, the chat header, the message list, media messages, the composer and the image preview use the ui components and Tailwind. Their eight CSS files are gone, and `App.css` only holds the page basics.
- New `Popover` and `ProgressBar` in `components/ui/`. `IconButton` has a filled `primary` tone and a `square` shape, `Button` a `plain` variant for text on a colored background, and `TextField` a `small` size and a `startAdornment`.
- `MediaCard` is the box around an attachment. Its color depends on whether the message was sent or received, through `data-side` on the bubble.
- The composer is a plain `textarea` that grows with `field-sizing`. Browsers without it grow with line breaks, but not with a long line that wraps.
- `ImagePreview` keeps its own focus handling; only its look moved.
- A few class names without styles are left (`sidebar-badge`, `sidebar-group-list`, `chat-message-list-loading-header`, `chat-message-system-message`), because tests look for them.

Visible differences: text lines are up to 2 px taller, message text is slightly narrower (MUI added letter spacing), the Edit and Delete buttons on a message are a little larger, the edit box has the focus ring of the other fields, Save shows "Saving..." instead of a spinner, and the account menu lines up with its button.

Checks: frontend tests, lint, typecheck, build, and the e2e login and chat tests that don't write data pass. In a browser, with every write request stubbed: account menu focus and closing, composer growth, loading older messages, a failed edit, a failed and a running upload, the lost connection banner, and the keyboard in the image preview. The `@mutate` specs were not run: they need an ephemeral stack.

JavaScript is now 730 kB (237 kB gzipped), down from 848 kB.

| Screen | Before | After |
|--------|--------|-------|
| Chat | ![](../photo/61_4_chat_before.png) | ![](../photo/61_4_chat_after.png) |
| Chat, Dark Purple | ![](../photo/61_4_darkPurple_chat_before.png) | ![](../photo/61_4_darkPurple_chat_after.png) |
| Account menu | ![](../photo/61_4_account-menu_before.png) | ![](../photo/61_4_account-menu_after.png) |
| Account menu, Dark Purple | ![](../photo/61_4_darkPurple_account-menu_before.png) | ![](../photo/61_4_darkPurple_account-menu_after.png) |
| Search without matches | ![](../photo/61_4_search-empty_before.png) | ![](../photo/61_4_search-empty_after.png) |
| Search without matches, Dark Purple | ![](../photo/61_4_darkPurple_search-empty_before.png) | ![](../photo/61_4_darkPurple_search-empty_after.png) |
| Media messages | ![](../photo/61_4_media-messages_before.png) | ![](../photo/61_4_media-messages_after.png) |
| Media messages, Dark Purple | ![](../photo/61_4_darkPurple_media-messages_before.png) | ![](../photo/61_4_darkPurple_media-messages_after.png) |
| Attachments to send | ![](../photo/61_4_media-draft_before.png) | ![](../photo/61_4_media-draft_after.png) |
| Attachments to send, Dark Purple | ![](../photo/61_4_darkPurple_media-draft_before.png) | ![](../photo/61_4_darkPurple_media-draft_after.png) |
| Edit message | ![](../photo/61_4_edit-message_before.png) | ![](../photo/61_4_edit-message_after.png) |
| Edit message, Dark Purple | ![](../photo/61_4_darkPurple_edit-message_before.png) | ![](../photo/61_4_darkPurple_edit-message_after.png) |
| Delete message | ![](../photo/61_4_delete-message_before.png) | ![](../photo/61_4_delete-message_after.png) |
| Delete message, Dark Purple | ![](../photo/61_4_darkPurple_delete-message_before.png) | ![](../photo/61_4_darkPurple_delete-message_after.png) |
| Image preview | ![](../photo/61_4_image-preview_before.png) | ![](../photo/61_4_image-preview_after.png) |
| Image preview, Dark Purple | ![](../photo/61_4_darkPurple_image-preview_before.png) | ![](../photo/61_4_darkPurple_image-preview_after.png) |

### Phase 5 - Remove MUI - **Done**

What changed:

- Removed `@mui/material`, `@emotion/react` and `@emotion/styled`. `buildTheme` is now `buildCssVars`, because the CSS variables are the only theme left.
- `index.css` imports all of Tailwind, including its reset (preflight). It is the only CSS file; `App.css` is gone.
- The reset made some utilities redundant (`border-0`, `bg-transparent`, `font-sans`, `no-underline`), so they are removed. It also removes list markers and link underlines, so the two lists and the links on the auth pages now ask for them.
- `.claude/rules/react.md` has a styling rule, `docs/architecture.md` names the new stack, and record 17 is superseded.

Visible differences: the reset's line height of 1.5 moves some text by a few pixels. The spinner shown while the session is checked is smaller (24 px instead of 40 px).

Checks: frontend tests, lint, typecheck, build, and the e2e login and chat tests that don't write data pass. All 22 screens of the screenshot script were compared before and after in Forest and Dark Purple, and the browser checks of phase 4 were repeated. The table shows a sample. The `@mutate` specs still have to run on an ephemeral stack.

| Bundle (minified) | Before phase 1 | Peak (phase 3) | Now |
|-------------------|----------------|----------------|-----|
| JavaScript | 686 kB | 848 kB | 635 kB (204 kB gzipped) |
| CSS | 48 kB | not recorded | 53 kB |

| Screen | Before | After |
|--------|--------|-------|
| Login | ![](../photo/61_5_login_before.png) | ![](../photo/61_5_login_after.png) |
| Register | ![](../photo/61_5_register_before.png) | ![](../photo/61_5_register_after.png) |
| Full group | ![](../photo/61_5_join-full_before.png) | ![](../photo/61_5_join-full_after.png) |
| Chat | ![](../photo/61_5_chat_before.png) | ![](../photo/61_5_chat_after.png) |
| Create group | ![](../photo/61_5_create-group_before.png) | ![](../photo/61_5_create-group_after.png) |
| Group details, Dark Purple | ![](../photo/61_5_darkPurple_group-details_before.png) | ![](../photo/61_5_darkPurple_group-details_after.png) |
| Edit message, Dark Purple | ![](../photo/61_5_darkPurple_edit-message_before.png) | ![](../photo/61_5_darkPurple_edit-message_after.png) |

## Examples (after)

The same focus style, in `components/ui/TextField.tsx`, for every text field:

```text
focus-within:border-primary focus-within:ring-3 focus-within:ring-focus-ring
```
