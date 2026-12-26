# Group Details Loses Its Permissions When the Sidebar Changes

> Status: done (found by the browser tests GRP-034 to GRP-036)

## Current Problem

The Group Details dialog fetches the caller's role and permissions, then can lose the permissions a moment later. The member rows lose their kick, ban, change-role and transfer buttons, and "Your access" shows "No explicit permissions available." while the role is still shown.

`GroupDetailsDialog` (now `GroupDetailsPanel`, [55](../tasks/55_FRONTEND_UI_REDESIGN.md)) has an effect that copies role and permissions from the `initialGroup` prop whenever that prop changes:

```tsx
currentUserPermissions: initialGroup.currentUserPermissions ?? previous.currentUserPermissions,
```

`initialGroup` is the chat page's `currentGroup`, the sidebar entry from `GET /api/groups`. That entry has `currentUserPermissions: []`, not `null`: `getUserGroups` leaves permissions out by design, and `GroupResponse.fromGroup` turns `null` into `List.of()`. So `??` keeps the empty list and overwrites the fetched permissions.

The effect runs each time `ChatPage` replaces the group object, which happens on any change to the `groups` state for that group: a sidebar summary update (`applyGroupSummaryUpdate`), a read mark (`markGroupAsRead` sets `unreadCount: 0`), or a moderated latest message. The dialog's own fetch does not call `onGroupUpdated`, so the sidebar entry keeps the empty list.

## Examples (status quo, before the fix)

1. Alice, the leader, promotes Bob and Carol, then opens the group and its Group Details. The dialog shows her permissions and the member actions.
2. Up to 3 seconds later the buffered sidebar update for the promotions arrives (`GroupSummaryUpdatePublisher` buffers per group for 3 s). `ChatPage` replaces the group object.
3. The dialog copies `[]` over its permissions. The action buttons disappear and "No explicit permissions available." is shown.

An action taken in the dialog triggers it as well. Alice bans Bob from the dialog: Bob leaves the roster and appears under "Banned users". When the group's sidebar update for the ban arrives, the dialog loses its permissions, and the "Banned users" section (shown only with `UNBAN_MEMBERS`) disappears with Bob in it.

Confirmed by `e2e/tests/group-roles.spec.ts` on the ephemeral stack. GRP-034 to GRP-036 set roles through the API and then open the dialog. With one worker they passed. With four workers the page loads faster than the 3-second buffer, and they failed: the snapshots show the right role (for example `LEADER`) with "No explicit permissions available." and no action buttons. The ban case (GRP-036) failed even with one worker: the snapshot after the ban shows "No explicit permissions available." and no "Banned users" section.

## Possible Solutions

### 1. Keep fetched permissions unless the update brings real ones

- How it works: in the effect, copy `initialGroup.currentUserPermissions` only when it is non-empty, or only when it differs from what the sidebar normally carries. Better: copy it only from sources that set it on purpose (a personal access update), and otherwise keep `previous`.
- Pros: one-line, local fix.
- Cons: "empty" and "not sent" stay indistinguishable; an empty list sent on purpose would be ignored (no role has zero permissions today, so this is not reachable).
- Recommended: Yes, together with 53.

### 2. Send `null` instead of `[]` when permissions were not loaded

- How it works: `GroupResponse.fromGroup` keeps `null` when no permissions were passed, so `??` falls back as intended.
- Pros: fixes the meaning at the source; also correct for `applyGroupSummaryUpdate`.
- Cons: changes the API contract; any client that expects an array must handle `null`.
- Recommended: Yes if the API contract may change.

### 3. Fix the source with record 53

- How it works: once the chat page loads role and permissions when a group is opened ([53](./53_MODERATORS_SEE_NO_MESSAGE_ACTIONS.md)), the sidebar entry of the open group holds real permissions, so the copy is harmless.
- Pros: no dialog change.
- Cons: the dialog stays fragile for any future source of `[]`.
- Recommended: No as the only fix.

## Implementation details

### Phase 1 - Stop the empty sidebar list from overwriting fetched permissions (solution 1) - **Done**

- `GroupDetailsPanel` takes permissions from `initialGroup` only when the list is not empty (`pickPermissions`). Otherwise it keeps the ones it already has for the same group. A personal access update always carries a non-empty list, so role changes still apply.
- The effect that fills the form had the same problem: it runs again when the group's name or description changes, and replaced the fetched group with the sidebar entry. It now uses `pickPermissions` too.
- The API is unchanged (solution 2 was not needed). The fix for [53](./53_MODERATORS_SEE_NO_MESSAGE_ACTIONS.md) also puts real permissions into the sidebar entry of the open group; this fix keeps the panel correct when that request is slow or fails.

### Phase 2 - Re-enable the affected browser tests - **Done**

- Removed `test.fixme` from the GRP-034 to GRP-037 tests in `e2e/tests/group-roles.spec.ts` and marked the rows done.
- Added tests to `GroupDetailsPanel.test.tsx` for a changed sidebar entry and a changed group profile.

## Examples (after the fix)

1. Alice, the leader, promotes Bob and Carol, then opens Group Details. When the buffered sidebar update arrives, the row menus stay.
2. Alice bans Bob from the panel. The Banned tab stays, with Bob in it.
3. Alice transfers leadership to Bob. Her personal access update carries the member permissions, so her management actions still disappear.

## Related or Known limit

- [53](./53_MODERATORS_SEE_NO_MESSAGE_ACTIONS.md): the chat page has no permissions for the same reason.
