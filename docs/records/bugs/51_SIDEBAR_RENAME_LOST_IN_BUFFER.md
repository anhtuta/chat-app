# A Group Rename Is Lost When a Message Follows It

> Status: in progress (phase 1 done; the browser test SIDE-027 is missing)

## Current Problem

If someone sends a message within 3 seconds after a group is renamed, the other members' sidebars keep the old name until they reload. A description change is lost the same way.

`GroupSummaryUpdatePublisher` collects the updates of a group for 3 seconds and sends only the last one ([11](../tasks/11_GROUP_SUMMARY_UPDATE_FANOUT_SCALING.md)):

```java
pendingUpdate.latestUpdate = safeUpdate;
```

This assumes that each update contains everything the previous one did, which is not true:

| Update | Name | Description | Latest message |
|---|---|---|---|
| Rename or description change (`forGroupProfileEvent`) | yes | yes | yes |
| Member joined, kicked, … (`forSystemEvent`) | yes | no | yes |
| Text message (`fromMessage`) | no | no | yes |

A text message therefore replaces the rename, and the name is never sent. The order matters: a message followed by a rename works, because the rename contains all the fields.

The frontend is not the problem. `applyGroupSummaryUpdate` already keeps the current value of a field that is missing from an update.

## Examples (status quo, before the fix)

1. `10:00:00` Alice renames "Team" to "Team 2026". The update is buffered with the new name.
2. `10:00:01` Alice writes "hi". The buffered update is replaced by one without a name.
3. `10:00:03` The buffer is sent: `{ "groupId": 1, "latestMessage": "hi", "name": null }`.
4. Bob's sidebar shows "Team" with the preview "hi".

Confirmed with a throwaway unit test: after a rename followed by a message, the update that was sent had `name = null`.

## Possible Solutions

### 1. Merge the buffered updates (chosen)

- How it works: when an update arrives and one is already waiting, combine them field by field. The newer value wins, and a missing value keeps the earlier one. Do this inside the existing `synchronized (pendingUpdate)` block.
- Pros: Fixes the name and the description, stays at one publish per 3 seconds, and needs no payload or frontend change.
- Cons: A new field in `GroupSummaryUpdate` must be added to the merge.
- Recommended: **Yes**.

If two instances buffer updates of the same group, each sends its own, and the client merges them by field. So the name isn't lost across instances.

### 2. Put the name and description in every message update

- How it works: `fromMessage` also takes the group's name and description.
- Pros: Every update is complete, so keeping only the last one is fine.
- Cons: Sends data that rarely changes with every message. A send that loaded the group just before the rename could put the old name back.
- Recommended: **No**.

### 3. Send profile changes immediately, without the buffer

- How it works: renames skip the buffer, as removals do today.
- Pros: The new name appears faster.
- Cons: A second path to every member, and membership updates would still lose their fields in the buffer.
- Recommended: **No**.

## Implementation details

Phase 1 - Merge in the buffer

- Add the merge and use it in `publishToGroupMembers`.
- Build a new object instead of changing the buffered one: a flush may be sending it at that moment.
- Tests: `SIDE-027` in the [sidebar-and-unread matrix](../../testing/features/sidebar-and-unread/matrix.csv), plus a unit test in `GroupSummaryUpdatePublisherTest` for a rename followed by a message.

> Done (2026-12-22), except the browser test:
>
> - `publishToGroupMembers` merges the new update into the buffered one with `merge`, which builds a new `GroupSummaryUpdate`. Tests: `SIDE-036` in `GroupSummaryUpdatePublisherTest`.
> - Missing: `SIDE-027`, which needs an ephemeral stack. No sidebar test exists in Playwright yet.

## Examples (after the fix)

1. `10:00:00` Alice renames "Team" to "Team 2026". The update is buffered with the new name.
2. `10:00:01` Alice writes "hi". It is merged into the buffered update: the name is kept, and the latest message becomes "hi".
3. `10:00:03` The buffer is sent: `{ "groupId": 1, "latestMessage": "hi", "name": "Team 2026" }`.
4. Bob's sidebar shows "Team 2026" with the preview "hi". Still one publish for the 3 seconds.

> Follow-up (2026-12-23, PR #36 review): the merge kept a buffered description when a later profile update cleared it, because an empty description was sent as `null` ("not changed"). `forGroupProfileEvent` now sends an empty description as `""`, so the merge keeps the clear and the client applies it live. Test: `publishToGroupMembers_descriptionSetThenCleared_sendsEmptyDescription`.

## Known limit

Buffers are per instance, so ordering across instances isn't enforced: a flush that stalls longer than 3 seconds can send an older name after a newer rename from another instance. A rename on its own had this exposure before the merge. Fixing it needs a profile version that the client checks (PR #36 review, not planned yet).
