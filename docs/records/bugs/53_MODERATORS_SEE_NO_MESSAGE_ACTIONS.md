# Moderators See No Edit or Delete on Others' Messages

> Status: done (found by the browser test GRP-038)

## Current Problem

A leader or co-leader who opens a group sees no **Message actions** button on other members' messages, so they cannot edit or delete them from the chat. The button appears only after something puts their permissions into the chat page's group entry: saving the group details, transferring leadership from the Group Details dialog, or receiving a personal access update because their own role changed. Opening the dialog alone does not help.

The chat page takes the current user's permissions from the sidebar list, which does not carry them:

- `ChatPage` loads the sidebar with `getGroups()` (`GET /api/groups`) and uses that entry as `currentGroup`. `ChatArea` passes `currentGroup?.currentUserPermissions` to each `ChatMessageItem`.
- `GroupService.getUserGroups` returns role and unread count only, by design: "Sidebar list: role + unread only. Permissions stay on getGroupDetails." `GroupResponse.fromGroup` turns the missing permissions into an empty list.
- `canEditMessage` and `canDeleteMessage` (`utils/messageModeration.ts`) need `EDIT_ANY_TEXT_MESSAGE` or `DELETE_ANY_MESSAGE` for another member's message. With an empty list both are false, so `ChatMessageItem` hides the button.
- Only `GroupDetailsDialog` (now `GroupDetailsPanel`, [55](../tasks/55_FRONTEND_UI_REDESIGN.md)) calls `getGroupDetails`. It keeps the result in its own state and passes it to `onGroupUpdated` only after a save or a leadership transfer, so `currentGroup` keeps the empty list.
- A personal access update (`buildAccessSummaryUpdate`, sent to a user whose role changed) carries permissions, so a member promoted while online does get the button.

The server is not affected: `PATCH` and `DELETE /api/messages/{id}` check the permission themselves.

Authors still see the button on their own messages, because owning the message does not need a permission.

## Examples (status quo, before the fix)

1. Alice creates "Team" with Bob as a member, so she is the leader. Bob sends "hello".
2. Alice opens "Team". Bob's message has no actions button.
3. Alice opens and closes Group Details. The button is still missing; it appears only if she saves the group details.

Confirmed by `e2e/tests/group-roles.spec.ts` (GRP-038) on the ephemeral stack: the leader's page showed Bob's message without the button (screenshot of the failed run), and the test timed out waiting for it. The page's group entry came from `GET /api/groups`, whose `currentUserPermissions` is `[]`.

## Possible Solutions

### 1. Load the group details when a group is opened

- How it works: when `currentChatId` changes to a group, `ChatPage` calls `getGroupDetails(groupId)` and merges role and permissions into the group entry, as `handleGroupUpdated` already does.
- Pros: small, frontend only; uses the existing endpoint and merge; the permissions are fresh each time a group is opened.
- Cons: one more request per group switch.
- Recommended: Yes.

### 2. Return permissions in the sidebar list

- How it works: `getUserGroups` maps each participant's role to its permissions (`GroupAuthorizationService.getPermissions(role)`), which needs no extra query.
- Pros: no extra request; every sidebar entry is complete.
- Cons: reverses a deliberate payload decision; the sidebar response grows for users in many groups.
- Recommended: No, unless the sidebar should show role-dependent controls.

### 3. Derive permissions from the role on the client

- How it works: the frontend keeps a copy of the role-to-permission table and computes permissions from `currentUserRole`.
- Cons: a second copy of the permission table that can drift from the server's.
- Recommended: No.

## Implementation details

### Phase 1 - Load role and permissions when a group is opened (solution 1) - **Done**

- `ChatPage` calls `getGroupDetails` when a group is opened and merges only the role and permissions into the sidebar entry. The rest of the response is ignored: its unread count is always 0, and its latest message can be older than one received in realtime.
- The request waits until the group is in the sidebar list. On a direct visit to `/group/{id}` the list may load later, and there would be no entry to merge into.
- `loadGroups` drops the empty permission list from `GET /api/groups` and keeps the permissions already loaded, so reloading the list (after creating a group) does not wipe them.
- If the request fails, the error is logged and the chat works as before, without moderator actions.

### Phase 2 - Re-enable the GRP-038 tests - **Done**

- Removed `test.fixme` from both GRP-038 tests in `e2e/tests/group-roles.spec.ts` and marked the row done.
- Added `ChatPage.test.tsx`: permissions are loaded when the sidebar list arrives late, and a sidebar update without permissions keeps them.

## Examples (after the fix)

1. Alice, the leader, opens "Team". Bob's message has edit and delete buttons, without opening Group Details.
2. Alice reloads the page on `/group/{id}`. The buttons are still there.
3. Bob, a plain member, still sees the buttons only on his own messages.

## Related or Known limit

- [54](./54_GROUP_DETAILS_PERMISSIONS_WIPED_BY_SIDEBAR.md): the same empty sidebar list can wipe the permissions the Group Details dialog fetched. Fixing this record with solution 1 or 2 also removes the empty list that triggers 54.
- Moderated edits and deletes are still not pushed in realtime (record [15](../tasks/15_GROUP_ROLES_AND_PERMISSIONS.md), Task 12.4).
