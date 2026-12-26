# Completing an Upload Twice Creates Two Messages

> Status: in progress (phases 1 and 2 done; the simultaneous-calls test is missing)

## Current Problem

One upload can end up as two chat messages. There are two separate causes, and fixing only one leaves the bug in place.

**Backend.** `MediaUploadSessionService.completeUploadSession` never checks whether the session is already completed. It sets `UPLOAD_SESSION_COMPLETED` at the end, but nothing reads it. A second `/complete` for the same session saves and publishes a second message. Two simultaneous calls can do the same.

This affects single-part uploads (up to 10 MB by default). For larger, multipart files the second call should fail instead, because the storage upload id is already used up (see [32](./32_MEDIA_MULTIPART_COMPLETE_COMPENSATION.md)). The user then gets an error for an upload that worked.

**Frontend.** The Retry button calls `uploadPendingMessage`, which always prepares a new session and uploads the files again. If the first `/complete` succeeded but its response was lost, Retry creates a second message at any file size. The backend can't detect this, because it sees two unrelated sessions.

## Examples (status quo, before the fix)

1. Alice sends a photo. The upload finishes and the page calls `/complete`.
2. The backend saves message `42` and publishes it. The connection drops before the response arrives.
3. Alice's page shows "Upload failed", although Bob already sees the photo.
4. Alice clicks Retry. A new session is prepared, the photo is uploaded again, and message `43` is created.

The backend part is confirmed with a throwaway unit test: two `/complete` calls for one session saved two messages. The frontend part was found by reading `ChatArea.tsx`.

## Possible Solutions

### 1. Lock the session and return the existing message (chosen)

- How it works:
  1. Add a nullable `message_id` to `media_uploads`.
  2. In `/complete`, load the session's rows with `SELECT … FOR UPDATE`, ordered by id, and check that they belong to the user.
  3. If they already have a `message_id`, return that message. Don't save, publish or enqueue anything.
  4. Otherwise continue as today, and store the new `message_id` in the same transaction.
- Pros: Repeated and simultaneous calls all get the same successful response. If the first call rolls back, the next one starts clean. Works across instances.
- Cons: Needs a migration. The row lock is held during the storage calls, but only calls for the same session wait, and the transaction already spans those calls today.
- Recommended: **Yes**.

Step 3 must come before the expiry check, so a late retry still gets its message.

### 2. Conditional update on the status

- How it works: `UPDATE … SET status = … WHERE upload_session_id = :id AND status <> 'UPLOAD_SESSION_COMPLETED'`. The request that updates no rows stops.
- Pros: No lock held while waiting for storage. It fits the claim planned in [32](./32_MEDIA_MULTIPART_COMPLETE_COMPENSATION.md).
- Cons: The losing request still needs a way to find the message, and must wait or fail while the winner is working.
- Recommended: **No** alone. Reconsider it when 32 is implemented, and keep `message_id` either way.

### 3. Refuse a second completion with 409

- How it works: check the status and return an error.
- Pros: Small.
- Cons: After a lost response, the user sees an error for a message that was sent. Without a lock, simultaneous calls still create duplicates.
- Recommended: **No**.

### Frontend: repeat the completion first (chosen, with 1)

- How it works: keep the `uploadSessionId` and the completion data on the pending message once the upload finishes. Retry repeats `/complete` for that session. It starts a new upload only if the server clearly answers that the session can't be completed, not after a network error.
- Pros: No duplicate after a lost response, and no second upload of the same files.
- Cons: Only safe after the backend fix: until then, repeating `/complete` is exactly what creates the duplicate.

## Implementation details

Phase 1 - Backend

- Flyway migration for `media_uploads.message_id` with a foreign key to `messages`, plus its rollback script.
- Locked repository query, early return and storing `message_id`.
- Tests: `MED-015` in the [media-messages matrix](../../testing/features/media-messages/matrix.csv), plus a simultaneous-calls test against a real database. Mocks can't show the lock working.
- Sessions completed before the migration have the completed status but no `message_id`. Refuse to complete them again (decided), which is enough to prevent a duplicate.

Phase 2 - Frontend

- Change Retry as described above, and test a lost `/complete` response followed by Retry.

When this is fixed, add a row to [race_condition_issues.md](../race_condition_issues.md).

> Done (2026-12-21), except the test against a real database:
>
> - Phase 1: `V19` adds `media_uploads.message_id` (rollback `U19`). `/complete` locks the session's rows with `findByUploadSessionIdForUpdate`, returns the stored message before the expiry check, refuses a completed session without `message_id`, and stores the id with the new message. Tests: `MED-015` in `MediaUploadSessionServiceTest`.
> - Phase 2: the pending message keeps `completion` (session id and completion data) once its files are uploaded. Retry repeats `/complete` with it, and only a 4xx answer (`ApiStatusError`) clears it so the next Retry uploads again. Tests: `MED-053` and `MED-054` in `ChatArea.test.tsx`.
> - Phase 2 follow-up (2026-12-26): Retry reads the pending message from a ref that a passive effect updated, so a click right after "Upload failed" appeared could miss `completion` and upload again. The ref is now updated in a layout effect. `MED-053` had been failing intermittently because of this.
> - Missing: `MED-055`, simultaneous calls against Postgres. No JUnit test uses Postgres yet, and H2 cannot prove the row lock.

## Examples (after the fix)

1. Alice sends a photo. `/complete` saves message `42` and stores it as the session's `message_id`. The response is lost, and Alice's page shows "Upload failed".
2. Alice clicks Retry. The page repeats `/complete` for the same session, without uploading the photo again.
3. The backend finds `message_id = 42` and returns message `42`. Nothing is saved, published or enqueued. Alice's page shows the photo as sent, and Bob still sees one message.
4. If the session had expired in the meantime, the same message is returned: the stored message is checked before the expiry.
5. A session completed before `V19` has no `message_id`. Completing it again fails with "Upload session was already completed" (4xx), so the page clears the session and the next Retry uploads again.

## Related

- [32](./32_MEDIA_MULTIPART_COMPLETE_COMPENSATION.md) (draft): storage completes, then the database rolls back. No message exists in that case. Here the message exists and is created again.
- [33](./33_MEDIA_SCAN_AND_COMPLETE_TX.md) (draft): moving the scan out of the same transaction.
