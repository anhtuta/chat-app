# Frontend UI Redesign

> Status: in progress (phases 1–7 done)

## Intro

This record plans how to bring the React frontend in line with the redesign on the [design canvas](https://claude.ai/artifact/Qzm9qDutCiezU11QRy2tSY) (page "Redesign"; page "Current UI" is a copy of today's screens for comparison). It covers all six screens: Login, Register, Join group, Chat, Create group and Group details, plus the light and dark themes.

The work is mostly frontend. Two parts need backend support: an invite preview for the Join page and a member count for the chat header.

Out of scope: mobile layouts (the design is desktop only), new chat features (reactions, threads, typing indicators), and changes to realtime delivery.

## Functional Requirements

- **Auth pages:** two-column layout (brand panel and form), a show/hide password toggle, and validation hints under each field as the user types (Register: length ≥ 3, passwords match). The submit button stays disabled until the form is valid.
- **Join page:** shows an invite preview for the token: group name, description, member count and limit, who created the link, and when it expires. "Join <group>" when signed in, "Sign in to join" when signed out. Shows a warning when the group is full and a message for revoked or expired links. Pasting a raw token stays available as a fallback.
- **Sidebar:**
  - Header icon buttons: Create group and Join with link.
  - Client-side search over group names.
  - Group rows with an initials avatar, the latest message time and an accent unread badge. The preview reads "You: …" for your own messages.
  - Account row with a ⋯ menu holding the theme picker (all six presets, as swatches) and Log out.
- **Chat header:** group avatar, name, member count, and a connection dot with "Connected" or "Reconnecting". A banner appears under the header while the connection is down. The Group details button is hidden in Public Chat.
- **Message list:**
  - Consecutive messages from the same sender are grouped: avatar, name and time only on the first.
  - Day dividers.
  - Own messages on the right in the accent color.
  - "Edited" label under edited messages.
  - Deleted messages shown as a dashed "Message deleted" placeholder.
  - Edit and Delete buttons appear on hover and on keyboard focus, wherever the user has the permission today ([53](../bugs/53_MODERATORS_SEE_NO_MESSAGE_ACTIONS.md)). Editing happens inline.
- **Composer:** attach icon, auto-growing textarea, send icon button, and the hint "Enter to send · Shift + Enter for a new line". Media drafts and upload status work as today.
- **Create group:** name, optional description, member limit with a "No limit" checkbox, people search, and chips for selected people.
- **Group details:** a right-side panel instead of a modal, with tabs:
  - Overview: profile fields, a plain-language "Your role" summary, and Leave group.
  - Members: search, Add people, role pill, and a per-row menu with Set role, Kick out and Ban. Transfer leadership stays for the Leader.
  - Invite links: expiry picker, Create, Copy (shows "Copied"), Revoke.
  - Banned: Unban.
- **Themes:** the six presets keep their ids and stored key (`chat-app-theme`). The three dark presets get the hand-tuned colors from the canvas's "Redesign — dark themes" row. Every screen takes its colors from the tokens, so screens without a dark design still follow the dark presets (decision 2).

## Non-Functional Requirements

- **Accessibility:**
  - Text meets 4.5:1 contrast on every theme. Today's Forest theme fails this, with `#609966` text on `#EDF1D6`.
  - Every action can be reached by keyboard, including the hover actions (`:focus-within`).
  - Icon-only controls have a `title` and `aria-label` (`.claude/rules/react.md`).
  - Dialogs and the side panel have an accessible name.
- **No behavior regressions:** permissions, realtime updates, unread counts and media flows behave exactly as today. This is a presentation change.
- **Performance:** message grouping is a pure O(n) pass, memoized per message list. Each sidebar row re-renders only when its own data changes.
- **Bundle:** Inter is self-hosted (`@fontsource/inter`, weights 400/500/600/700), with no runtime call to Google Fonts. The app is served from Spring's `static/`.
- **Conventions:** keep MUI, the per-component CSS files and the `*-wrapper` root class from `.claude/rules/react.md`.

## Use cases

1. A user signs in, mistypes, and sees the hint under the field instead of an alert at the top.
2. A new user registers and watches the password hints turn green as they type.
3. A signed-out user opens `/join/<token>`, sees which group it is and who invited them, signs in, and lands back on the Join page ready to join.
4. A user opens a full group's link and sees the member-limit warning without trying to join first.
5. A user filters the sidebar by typing part of a group's name.
6. A user switches to Dark Purple from the account menu. The whole app changes theme, and the choice is still there after a reload.
7. A user reads a burst of messages from one sender, shown as one group under a single avatar.
8. A user tabs to their own message, presses Edit, changes the text inline and saves.
9. The connection drops. The header dot turns amber and the banner explains that messages will arrive when the connection is back.
10. A Co-leader opens Group details, switches to Members, and changes an Elder's role from the row menu.
11. A Co-leader creates a 7-day invite link and copies it.

## Possible Solutions

### How to apply the redesigned themes?

**A. Keep the CSS-variable presets and feed them into the MUI theme.** `tokens.ts` stops deriving most colors with `mix()` and holds a full token set per preset, using the values from the canvas. `App.tsx` builds the MUI theme from the same tokens: `palette.mode` (`dark` for dark presets), `primary`, `background`, `text`, `error`, `shape.borderRadius: 10`, Inter typography, and `MuiButton` `textTransform: none`.
- Pros: small change, keeps the existing `--color-*` names that the component CSS already uses, and MUI parts (menus, dialogs, inputs) follow the theme.
- Cons: two places describe colors (CSS variables and the MUI palette), though both are built from one object.
- Recommended: Yes.

**B. MUI `CssVarsProvider` with `colorSchemes`.**
- Pros: one source, and MUI writes the CSS variables itself.
- Cons: every component CSS file would have to move to `--mui-*` names. MUI only has light and dark schemes, so six presets become extra work.
- Recommended: No. Worth it only if the presets shrink to light and dark.

**C. Drop MUI for hand-written components.**
- Pros: full control over the look.
- Cons: a rewrite, and the accessibility MUI gives for free (focus traps, menus, tabs) would be lost.
- Recommended: No.

### How to show the invite preview on the Join page?

**A. New endpoint `GET /api/groups/join-links/{token}/preview`.** It looks up the link by token hash, the same way join does, and returns `{ groupName, description, memberCount, maxMembers, createdByFullname, expiresAt, status }`, where `status` is `ACTIVE`, `EXPIRED`, `REVOKED` or `FULL`. It requires no login, so signed-out users can see it.
- Chosen: the preview works without login (decision 3).
- Pros: matches the design, and users learn that a group is full or a link is dead before they try to join.
- Cons: anyone holding the token can read the group's name and description. The token is already a secret that lets you join, so this exposes less than joining does. Needs rate limiting. The app had none, not even on the auth endpoints, so Phase 7 adds it for this endpoint.
- Recommended: Yes.

**B. No preview. Show the result only after `POST …/join`.**
- Pros: no backend work.
- Cons: the page stays as plain as it is today, and the main redesign idea for this screen is lost.
- Recommended: No. Use it only if exposing the group name before joining is unacceptable.

### How to get the member count for the chat header?

**A. Read it when the chat opens.** Use `totalElements` from the existing members page (`GET /api/groups/{id}/members?size=1`), cache it per group, and refresh it on membership system messages (`USER_JOINED`, `USER_LEFT`, `USER_KICKED`, `USER_BANNED`).
- Pros: no backend change.
- Cons: one extra request each time a chat opens.
- Recommended: Yes.

**B. Add `memberCount` to `GroupResponse` and `GroupSummaryUpdate`.**
- Pros: the count is available up front, and the sidebar could show it too.
- Cons: needs one grouped count query when listing groups (or an N+1 risk), and every membership change must publish a sidebar update.
- Recommended: No, unless the sidebar later needs the count.

### How to build the Group details side panel?

**A. MUI `Drawer` (`anchor="right"`, width 480) with `Tabs`.** Set the paper's `role="dialog"` and `aria-labelledby` to the group-name heading. The existing section components (`GroupProfileSection`, `GroupMemberList`, …) move into tab panels.
- Pros: reuses the current data loading and permission logic ([54](../bugs/54_GROUP_DETAILS_PERMISSIONS_WIPED_BY_SIDEBAR.md)). Only the layout changes.
- Cons: e2e looks up `dialog { name: "Group Details" }`, so the tests need the new name.
- Recommended: Yes.

**B. Keep the `Dialog` and add tabs inside it.**
- Pros: smaller change.
- Cons: still covers the chat, so you can't see the effect of a moderation action while you make it.
- Recommended: No.

## High level Architecture/Design

The component tree after the change (new items marked `+`):

```
App (ThemeProvider from tokens) ─ routes
├─ LoginPage / RegisterPage ── + AuthLayout (brand panel + form column)
├─ JoinGroupPage ── + InvitePreviewCard ── api.getJoinLinkPreview(token)
└─ ChatPage
   ├─ Sidebar
   │   ├─ + SidebarSearch
   │   ├─ SidebarGroupItem (+ avatar, time, badge)
   │   └─ SidebarUserDetails ── + AccountMenu (+ ThemeSwatches, Log out)
   ├─ ChatArea
   │   ├─ ChatAreaHeader (+ avatar, member count, connection dot, + ReconnectBanner)
   │   ├─ ChatMessageList ── + groupMessages() util ── + DayDivider
   │   │   └─ ChatMessageItem (+ grouped header, + inline actions)
   │   └─ ChatMessageComposer (restyled)
   ├─ CreateGroupModal (+ description, chips, search, No limit)
   └─ GroupDetailsDialog → GroupDetailsPanel (Drawer + Tabs)
       ├─ Overview: GroupProfileSection, + RoleSummary, LeaveGroupSection
       ├─ Members: GroupMemberList / GroupMemberListItem (+ row menu)
       ├─ Invite links: GroupJoinLinksSection
       └─ Banned: GroupBannedMemberList
```

Core models (frontend):
- `ThemePreset { id, label, mode: "light" | "dark", tokens: Record<TokenName, string> }`. The token names are the canvas's (`bg`, `side`, `panel`, …, listed in Phase 1), and each maps onto one `--color-*` variable.
- `MessageGroup { senderKey, isOwn, isSystem, dayKey, messages: ChatMessage[] }`, produced by `groupMessages(messages, currentUsername)`.
- `JoinLinkPreview { groupName, description, memberCount, maxMembers, createdByFullname, expiresAt, status }`.

API draft:
- `GET /api/groups/join-links/{token}/preview`, no login required, returning `200 JoinLinkPreview`. An expired or revoked link returns only its `status`. An unknown token returns `404`, an archived group `400`. Limited to 60 requests a minute per IP, then `429`.
- No other new endpoints. `createGroup(name, participants, maxMembers, description)` already sends a description ([api.ts](../../../chat-app-frontend/src/services/api.ts)), and the backend accepts it (`CreateGroupRequest.description`).

## Implementation details

Each phase ships on its own and keeps the e2e suite green. Phases 2–7 can go in any order after Phase 1. Each phase saves before and after screenshots of the screens it changes in `docs/records/photo/`, as `55_<phase>_<screen>_before.png` and `55_<phase>_<screen>_after.png`.

- **Phase 1 – Theme tokens and MUI theme:** **Done.** themes are data that one function reads. There are no theme-specific components (`ThemedButton`, `DarkSidebar`, …). The pattern:
  1. **One token contract.** `TokenName` names a role, not a color. `tokens: Record<TokenName, string>` makes a preset that misses a token fail to compile.
  2. **Presets written out in full, from the canvas.** Each preset in `tokens.ts` is a flat map of the canvas's hand-tuned values. `mix()`, `alpha()` and the luminance check go away. Derived colors are why Forest fails contrast today, and a formula can't pick the canvas's choices, such as dark text on the cyan and green accents but white text on purple. Tokens that are the same across a mode go in one shared object per mode (`lightStatus`, `darkStatus`: `danger`, `dangerInk`, `warn*`, `ok`, `warnDot`), spread into each preset.
  3. **One adapter.** `buildTheme(preset)` returns both the `--color-*` CSS variables and the MUI theme. The MUI theme sets `palette.mode`, `primary` (`acc` / `accInk`), `background` (`bg` / `panel`), `text` (`ink` / `ink2`), `error` (`danger`), `divider` (`line`), `shape.borderRadius: 10`, Inter, `MuiButton` `textTransform: none`, plus `styleOverrides` for `MuiOutlinedInput`, `MuiDialog`, `MuiMenu` and `MuiDrawer`. With those overrides MUI parts follow the theme by themselves, so `groupDetailsFieldSx.ts` and the `!important` color rules on MUI classes can be deleted. `App.tsx` calls it once per theme change, as `resolveThemeTokens` is called today.
  4. **Components never use hex values.** Colors come only from `var(--color-…)` or the MUI palette.
  - The theme ids stay as they are (`forest`, `ocean`, `arcticBlue`, `darkSlate`, `darkForest`, `darkPurple`). The canvas calls Arctic Blue `arctic`, but the stored key keeps `arcticBlue`. Remove the ids that have no preset (`mossNight`, `darkNeon`, `darkOcean`) from `types/theme.ts`.
  - Update the `:root` block in `index.css`, which paints Forest before React loads, to the new Forest values and names.
  - Self-host Inter (`@fontsource/inter`).
  - Unit test: every preset's text/background pairs meet 4.5:1, at least `ink`/`bg`, `ink`/`panel`, `ink`/`bubble`, `ink2`/`panel`, `muted`/`panel`, `accInk`/`acc`, `softInk`/`soft`, `warnInk`/`warnBg`, `dangerInk`/`danger`, `link`/`panel`.
  - Token mapping. Today's 40 variables become 28, one per canvas token: 15 names are kept, `--color-error` gets a value (`Sidebar.css` already reads it, with a fallback), and 12 are new. A name not in the table is removed, and its few uses move to the token in the last column.

    | Canvas token | Used for | CSS variable | Today's names folded in |
    |---|---|---|---|
    | `bg` | app and message-list background | `--color-surface` | `surface-muted` |
    | `side` | sidebar background | `--color-surface-sidebar` (new) | |
    | `panel` | header, dialogs, side panel, cards, composer | `--color-surface-raised` | |
    | `bubble` | received message | `--color-message-received` | |
    | `line` | borders, dividers | `--color-border` | `border-soft` |
    | `line2` | strong border: input hover, dashed "Message deleted" | `--color-border-strong` | |
    | `ink` | body text, headings | `--color-text-primary` | `text-heading` |
    | `ink2` | secondary text | `--color-text-secondary` | |
    | `muted` | hints, times, placeholders | `--color-text-muted` | `text-tertiary` |
    | `acc` | own messages, primary buttons, unread badge | `--color-primary` | `primary-dark`, `--gradient-brand` (the design has flat fills) |
    | `accInk` | text and icons on `acc` | `--color-on-primary` (new) | |
    | `soft` | selected row, role pill, chips | `--color-selection-bg` | `primary-soft`, `status-success-bg`, `status-success-soft` |
    | `softInk` | text on `soft` | `--color-on-selection` (new) | |
    | `hover` | row and icon-button hover | `--color-surface-hover` | `surface-subtle` |
    | `field` | input background | `--color-surface-soft` | |
    | `link` | links | `--color-link` | |
    | `danger` | errors, field hints, destructive actions | `--color-error` | `status-error-text`, `auth-error-text`, `status-live-error` when it marks an error |
    | `dangerInk` | text on a `danger` fill | `--color-on-error` (new) | |
    | `warnBg` | reconnect banner, full-group warning | `--color-warning-bg` (new) | `status-error-bg`, `status-error-soft`, `auth-error-bg` |
    | `warnInk` | text on `warnBg` | `--color-warning-text` (new) | |
    | `warnLine` | border of `warnBg` boxes | `--color-warning-border` (new) | |
    | `ok` | "Connected" dot, success text | `--color-status-success-text` | `status-live-text` |
    | `warnDot` | "Reconnecting" dot | `--color-status-warning` (new) | `status-live-error` when it marks the connection |
    | `disabled` | disabled send and submit | `--color-disabled` (new) | |
    | `avInk` | initials on the current user's avatar | `--color-avatar-ink` (new) | |
    | `ring` | focus ring | `--color-focus-ring` (new) | |
    | `shadow` | dialog, menu and panel shadow | `--color-shadow` (new) | `shadow-soft`, `shadow-medium`, `shadow-strong`, `shadow-brand` |
    | `overlay` | modal backdrop | `--color-overlay` | `overlay-soft` |
    | (none) | header Logout button, which moves to the account menu (Phase 3) | | `button-ghost`, `button-ghost-hover`, `button-ghost-border` |

  - `text-muted` is used for body text today (received messages, form labels in `ChatArea.css` and `CreateGroupModal.css`). Point those rules at `--color-text-primary` in this phase, or they turn grey.
  - Avatars keep the canvas's light pastel tints (e.g. `#E8D7F1`) in the dark themes too, so there is one tint set (`theme/avatarTints.ts`).
- **Phase 2 – Auth pages:** **Done.**
  - Add `AuthLayout` and update Login and Register: show password, inline hints, disabled submit.
  - The buttons say "Sign in" (decision 1). Update `login.spec.ts`, `auth.setup.ts` and the other specs that click the `Login` button.
- **Phase 3 – Sidebar:** **Done.**
  - Search, avatars, latest message time from `latestMessageAt`, badge styling.
  - Account menu with theme swatches and Log out; the theme `<Select>` goes away.
  - The heading drops the emoji, so update the `/💬 Chats/` selector.
- **Phase 4 – Chat header, message list and composer:** **Done.**
  - Add `groupMessages()` with unit tests: grouping by sender, system messages breaking a group, day changes.
  - Day dividers, inline actions instead of the ⋮ menu (keep the accessible names "Edit message" and "Delete message"), "Edited" label, reconnect banner.
  - Member count from Possible Solutions A.
  - Update `chat.spec.ts` (it uses `menuitem` and "🟢 Connected").
- **Phase 5 – Create group:** **Done.** description field, people chips and search, "No limit" checkbox. No API change. The people list (`PeopleCheckList`) is shared with the "Add members" dialog.
- **Phase 6 – Group details panel:** **Done.**
  - Drawer with Tabs. `RoleSummary` maps `currentUserPermissions` to sentences.
  - Row menu for member actions. Keep the confirm dialogs and their names, or update `group-roles.spec.ts` in the same change.
  - Set role applies from the menu at once, without the old "Change role" dialog, as on the canvas. Kick, ban and transfer still ask first.
  - Saving the profile keeps the panel open and shows "Saved". The old dialog closed.
  - Tab panels stay mounted while hidden, because a new invite link's token exists only in the links tab's state.
  - Bug [54](../bugs/54_GROUP_DETAILS_PERMISSIONS_WIPED_BY_SIDEBAR.md) is not fixed here. When it strikes, the row menus and the Invite links and Banned tabs disappear, and an open one falls back to Overview.
- **Phase 7 – Join invite preview:** **Done.**
  - Backend: the preview endpoint, an integration test (statuses: active, expired, revoked, full) and the rate limit.
  - Frontend: `InvitePreviewCard`, with the token field moved into a "Have a token instead?" disclosure.
  - Opening a link while signed in no longer joins at once. The user sees the invite and presses "Join <group>".
  - A full group's page still offers "Already a member? Open the group", because the preview doesn't know who is asking.
  - `RateLimitService` counts requests in Redis, so the limit holds across instances. If Redis fails, requests pass. It counts by the connection's address, so behind a reverse proxy set `server.forward-headers-strategy`, or all users share one limit.
- **Phase 8 – Docs and screenshots:**
  - Update `docs/features/` for each changed screen: group-chat, sidebar-and-unread, group-roles-and-permissions, authentication.
  - Update the traceability rows in `docs/testing/features/` for any e2e that changed.

Decisions (2026-12-24):
1. The auth buttons say "Sign in", as in the design. The e2e selectors change to match.
2. The other five screens get no separate dark designs. Their dark look comes from the theme tokens during implementation, with the canvas's dark Chat screens as the reference.
3. The join-link preview works without login (Possible Solutions A).

## Future Higher-Scale Path

- Responsive layout: the sidebar becomes a drawer below 900 px, and Group details opens full screen on phones.
- A user-level "follow the system light/dark setting" option on top of the presets.
- Virtualize the message list (e.g. `react-virtuoso`) once groups regularly hold thousands of loaded messages. Grouping then runs on the visible window plus one group either side.
- Move `memberCount` into `GroupResponse` (Possible Solutions B) if the sidebar starts showing it.
