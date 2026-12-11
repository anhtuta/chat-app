# Message Moderation vs Membership Auth Race

> Status: done

Severity: 🟡 Minor

## Current Problem

`MessageModerationService.editMessage` / `deleteMessage` call `requireCanEditMessage` / `requireCanDeleteMessage`, then later save the message in the same transaction. A concurrent kick, ban, leave, or role demotion can remove or weaken the actor’s group membership **after** that check and **before** (or interleaved with) the message write.

Result: a user who is no longer allowed to moderate can still complete an edit/delete that was authorized on a stale membership/role snapshot.

This is check-then-act (TOCTOU) across **two resources**: `group_participants` (auth) and `messages` (write).

Related code:

- `MessageModerationService.editMessage` / `deleteMessage` (`requireCan*` then `messageRepository.save`)
- `GroupAuthorizationService.requireCanEditMessage` / `requireCanDeleteMessage`
- Membership mutations in `GroupMembershipService` (kick, ban, leave, role update)

Giải thích đơn giản 1 case:

- User thực hiện sửa/xoá message trong nhóm
- `editMessage` / `deleteMessage` kiểm tra quyền trước khi lưu message
- Ngay lúc này, Co-Leader kick/ban user đó
- `editMessage` / `deleteMessage` tiếp tục lưu message
- Kết quả: user vẫn có thể sửa/xoá message sau khi bị kick/ban

Thực ra cái lỗi này cũng ko nghiêm trọng lắm, nếu xảy ra cũng ko gây thiệt hại gì!

## Examples (status quo — not fixed)

Role rules from [15_GROUP_ROLES_AND_PERMISSIONS.md](../tasks/15_GROUP_ROLES_AND_PERMISSIONS.md): nobody can kick/ban the `LEADER` via manage-target APIs. Own-message races use a `MEMBER`; moderate-anyone races use `CO_LEADER` (`EDIT_ANY_TEXT_MESSAGE` / `DELETE_ANY_MESSAGE`). Public messages are owner-only and have **no** `group_participants` row — this race does not apply there.

`editMessage` / `deleteMessage` today: load message (no lock) → `requireCanEditMessage` / `requireCanDeleteMessage` (unlocked membership/role read) → mutate + `save`. Kick/ban/leave/demote take the group lifecycle lock (doc 24) but **moderation did not share that lock**, so the two TXs interleave.

### 1. Kick member, they still edit their own text

Alice is `MEMBER` (may edit her own group text). Bob is `LEADER` (can kick Alice).

1. Alice starts `PATCH /api/messages/{id}` on a text message she sent in the group.
2. `requireCanEditMessage` sees she is the owner and `requireMember` succeeds.
3. Bob’s concurrent kick deletes Alice’s `group_participants` row and commits.
4. Alice’s request writes `message_edit_history` and saves new `content`.

**Broken outcome:** A kicked member still edits a group message.

### 2. Ban member, they still delete their own message

Alice is `MEMBER` (may delete her own group message, text or media). Bob is `LEADER` / `CO_LEADER` (can ban).

1. Alice starts `DELETE /api/messages/{id}` on her message.
2. `requireCanDeleteMessage` → owner path → `requireMember` succeeds (not banned yet).
3. Bob’s concurrent ban inserts a ban row and removes membership; commits.
4. Alice’s request sets `deleted_at` / `deleted_by` and saves.

**Broken outcome:** A banned user still soft-deletes a group message.

### 3. Demote co-leader, they still edit someone else’s text

Alice is `CO_LEADER` (`EDIT_ANY_TEXT_MESSAGE`). Charlie sent a text message. Bob is `LEADER` (can demote Alice to `MEMBER`).

1. Alice starts `PATCH /api/messages/{id}` on Charlie’s message.
2. `requireCanEditMessage` takes the moderator path; `EDIT_ANY_TEXT_MESSAGE` passes.
3. Bob demotes Alice to `MEMBER` and commits (`MEMBER` cannot edit others’ messages).
4. Alice’s request still saves Charlie’s new content and an edit-history row attributed to Alice.

**Broken outcome:** A former co-leader still moderates another member’s text.

### 4. Kick co-leader, they still delete someone else’s message

Alice is `CO_LEADER` (`DELETE_ANY_MESSAGE`). Charlie’s message is still visible. Bob is `LEADER` (can kick Alice).

1. Alice starts `DELETE /api/messages/{id}` on Charlie’s message.
2. `requireCanDeleteMessage` passes `DELETE_ANY_MESSAGE` while she is still `CO_LEADER`.
3. Bob kicks Alice; her participant row is gone.
4. Alice’s request still soft-deletes Charlie’s message.

**Broken outcome:** A removed moderator still deletes another member’s message.

### 5. Member leaves, then their in-flight edit commits

Alice is `MEMBER` editing her own text. She also hits leave on another tab.

1. Alice’s edit passes `requireMember`.
2. Alice’s leave commits (participant row deleted; last-member leave may also archive — doc 21).
3. The edit TX saves new content.

**Broken outcome:** A user who already left still mutates a group message.

These are TOCTOU:

- **time of check** = unlocked `requireCanEditMessage` / `requireCanDeleteMessage`
- **time of use** = `messageRepository.save` after membership/role on another table already changed.

## Not the same as doc 19

| Doc                                                                                          | Race                                                             | Resource                               | Typical fix                                            |
| -------------------------------------------------------------------------------------------- | ---------------------------------------------------------------- | -------------------------------------- | ------------------------------------------------------ |
| [19_MESSAGE_MODERATION_OPTIMISTIC_LOCKING.md](./19_MESSAGE_MODERATION_OPTIMISTIC_LOCKING.md) | Two moderations on the **same message** (edit/edit, edit/delete) | `messages` row                         | `@Version` / conditional update on the message         |
| **This doc**                                                                                 | Moderation vs **membership/role** change                         | `group_participants` (+ message write) | Lock participant (or re-check/CAS auth with the write) |

`@Version` on `Message` does **not** fix this: the loser’s membership can still change without touching the message version.

## Possible Solutions

### 1. Lock participant row across auth + moderation write

- How it works: `SELECT … FOR UPDATE` on the actor’s `group_participants` row (when group message) before auth; membership mutations take the same lock before delete/role update.
- Pros: Same pattern as [21_LAST_MEMBER_LEAVE_CONCURRENT_JOIN.md](./21_LAST_MEMBER_LEAVE_CONCURRENT_JOIN.md); clear serialization.
- Cons: Must lock on every membership path that can revoke edit/delete rights; public messages have no participant row.
- Recommendation for our problem: **Yes** (strong candidate).

### 2. Re-validate membership/role immediately before save (or in a conditional UPDATE)

- How it works: After building the edit, re-run auth or `UPDATE … WHERE` only if actor still has membership/role.
- Pros: No long-held lock if the second check is cheap.
- Cons: Easy to miss a path; two checks can still race unless the final write is conditional on auth state.
- Recommendation: Acceptable if paired with an atomic condition; alone it only shrinks the window.

### 3. Ignore (status quo)

- Pros: Rare in practice (kick + edit same instant).
- Cons: Permission revocation is not enforceable at write time.
- Recommendation: **No** long-term.

## Recommendation

Treat as a **separate** follow-up from message `@Version` (doc 19). Prefer locking (or otherwise serializing) the participant lifecycle with moderation auth for group messages, plus concurrency tests: edit/delete racing with kick, ban, and demote.

## Implementation details

- Group edit/delete call `GroupMembershipService.lockActorParticipantForModeration` (`SELECT … FOR UPDATE` on the actor’s `group_participants` row, no join-lock on `groups`) **before** `requireCanEditMessage` / `requireCanDeleteMessage`. Public messages skip the lock.
- Kick/ban/leave/demote still lock `groups` first (docs 21/24). They serialize with moderation because they `DELETE`/`UPDATE` the same participant row the edit holds — no extra `FOR UPDATE` on that row is required.
- Group-summary refresh (`refreshGroupLatestMessage` updates `groups`) runs after the moderation TX has committed, so that TX does not `UPDATE groups` while holding the participant lock (that order deadlocks with kick: group lock then participant delete).
- `ensureActive` still runs after the participant lock (lazy load of `group`); archived groups reject moderation.
- Unit tests: participant lock-before-auth; public edit never locks; missing participant never reaches auth.

Why it changed: a `groups` row lock was correct for kick vs edit but serialized every concurrent edit in a large group. The planned mutex is the actor’s membership row.

## After the fix

~~Group edit/delete take `lockActiveGroup` before auth, then save under that lock.~~

Group edit/delete take `SELECT … FOR UPDATE` on the **actor’s** `group_participants` row before auth, then save under that lock. Kick/ban/leave `DELETE` and demote `UPDATE` that same row wait; unrelated members editing other messages do not share that lock.

| Example                            | What happens after the fix                                                                                                                                 |
| ---------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------- |
| 1. Kick vs own edit                | Kick’s delete of Alice’s participant waits on Alice’s row lock (or Alice’s lock fails if kick already deleted it). Auth and save cannot split around kick. |
| 2. Ban vs own delete               | Same serialization on Alice’s participant row.                                                                                                             |
| 3. Demote vs edit others           | Demote’s role `UPDATE` waits on Alice’s participant lock; after demote, `EDIT_ANY_TEXT_MESSAGE` fails.                                                     |
| 4. Kick co-leader vs delete others | After kick, Alice has no row to lock / `requireMember` fails.                                                                                              |
| 5. Leave vs own edit               | Leave’s delete waits on the same participant row; after leave, `requireMember` fails.                                                                      |

Tại sao KHÔNG dùng `lockActiveGroup`?

- Cách này không sai, nhưng ko tối ưu.
- Nếu 1 group có rất nhiều member, và nhiều người cùng edit message 1 lúc, thì khi lock group, mọi lượt edit sẽ bị tuần tự hoá (serialized).
- Alice editing her message and Charlie editing his do not share auth state, so they should not wait on each other.

## Lesson (look back here)

Authorization at the start of a TX is not enough if another TX can revoke that authorization on a **different table** before you write. Lock or CAS the auth source of truth together with the privileged write — don’t confuse that with optimistic locking on the message row alone.

## Can we replace this with Redis lock?

Yes, Redis _can_ be the mutex — but for doc 23 it is a worse fit than for doc 24, and it only works if **kick/ban/leave/demote take the same Redis key**. Mixing Redis on edit with the current DB locks does **not** close the race.

**What the DB lock is doing here**

Doc 24’s `groups` `FOR UPDATE` is an _explicit shared mutex_: every membership path calls `lockActiveGroup` first.

Doc 23 is different. The edit holds `FOR UPDATE` on Alice’s `group_participants` row. Kick never takes that lock on purpose; it still serializes because Postgres makes `DELETE`/`UPDATE` of that row wait. The database is both mutex and the table being mutated.

**Why a Redis lock on edit alone is not enough**

If Alice’s edit takes `SET NX` on `group:participant:{groupId}:{aliceId}` and Bob’s kick only does `lockActiveGroup` then `DELETE` Alice:

- Redis and Postgres do not wait on each other
- Bob can delete the row and commit while Alice still holds Redis
- Alice’s `requireCan*` already passed (or she still has a stale in-TX snapshot) and she saves the message

So Redis does **not** replace the participant row lock unless every path that revokes edit/delete rights also acquires **that same key** before it writes:

- kick / ban / leave / demote of Alice → `group:participant:lock:{groupId}:{aliceId}`
- Alice’s edit/delete → same key
- auth only after acquire
- Redis released **after** the DB transaction commits (same `finally`-before-commit trap as doc 24)

Unrelated edits stay parallel if the key is per member, not per group. A Redis lock on `group:{groupId}` would bring back the coarse queue you already rejected.

**Same Redis design rules as doc 24**

A fixed TTL `SET NX EX` is still unsafe (expiry while the TX is running). You still need lease renewal, fencing, token-safe unlock, and unlock after commit. DB unique constraints stay the source of truth.

**Lock order if you keep both**

If kick still uses a group mutex (DB or Redis) **and** a per-user Redis lock, always take **group then participant**. Edit should take **only** the participant key, or you serialize the whole group again. Do not mix “edit uses Redis, kick uses only `findByIdForUpdate`.”

**Recommendation (same as doc 24, stronger here)**

Keep the current participant `FOR UPDATE`. It is simpler, tied to the TX, and coordinates with kick/ban for free. Use Redis only if you already have a project-wide distributed lock (renewal + fencing) and you are willing to put that key on **every** membership mutation that touches that user — not just on `editMessage` / `deleteMessage`.
