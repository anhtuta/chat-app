# Database writes after commit

> Status: done

Code that runs after a transaction commits cannot write to the database with the
default `@Transactional`. Two features did, and both failed. This record explains
why, how they were fixed, and what to watch for next time.

## 1. Current Problem

`util/AfterCommit.run(...)` defers a side effect until the surrounding
transaction commits. Two of those side effects wrote to the database:

| Caller | After-commit write | What went wrong |
| --- | --- | --- |
| `MediaProcessingResultService` → `ReplacedOriginalObjectCleanupService.deleteOriginal` | `MessageMediaRepository.clearReplacedOriginalObjectKey` | The object was deleted, but the pending marker stayed until the 60s sweep cleared it. |
| `MessageModerationService.refreshGroupSummaryIfNeeded` | `MessageService.refreshGroupLatestMessage` | The group preview was never updated, so a reload showed edited or deleted text. |

Both failed with:

```
org.springframework.dao.InvalidDataAccessApiUsageException: no transaction is in progress
Caused by: jakarta.persistence.TransactionRequiredException: no transaction is in progress
```

`AfterCommit` catches and logs exceptions, so the HTTP request still succeeded.
The only sign was an error in the log.

## 2. Why it happens

On commit, Spring does these steps in order:

1. Commit the JPA transaction.
2. Run the `afterCommit` callbacks.
3. Unbind the `EntityManager` and connection from the thread.

During step 2 the finished transaction's resources are still bound to the thread.
A method with the default `Propagation.REQUIRED` sees them, concludes that a
transaction exists, and **joins it** instead of starting one. That transaction
has already committed, so:

- a bulk `UPDATE` (`@Modifying` query) throws `TransactionRequiredException`;
- joining also means nothing commits when the method returns.

Spring's `TransactionSynchronization.afterCommit` Javadoc warns about this and
says to use `PROPAGATION_REQUIRES_NEW` for transactional work started there.

```mermaid
sequenceDiagram
    participant S as Service (@Transactional)
    participant TX as Transaction manager
    participant A as afterCommit action
    participant DB as Database
    S->>TX: method returns
    TX->>DB: COMMIT
    TX->>A: run callback (old resources still bound)
    alt REQUIRED (default)
        A->>TX: join the finished transaction
        A--xA: UPDATE fails, no transaction in progress
    else REQUIRES_NEW
        A->>TX: suspend old resources, begin new transaction
        A->>DB: UPDATE
        A->>DB: COMMIT
        TX-->>A: restore old resources
    end
    TX->>TX: unbind and clean up
```

## 3. Possible Solutions

### `REQUIRES_NEW` on the method that writes

Suspends what is bound to the thread and opens a new `EntityManager`, connection
and transaction.

- Pros: one line; the method works from any caller.
- Cons: see [Side effects](#6-side-effects-of-requires_new).
- Recommended: Yes. Used here.

### `TransactionTemplate` with `PROPAGATION_REQUIRES_NEW` at the call site

- Pros: only the after-commit path changes behavior.
- Cons: every after-commit caller has to remember it.
- Recommended: No. Use it when the same method must also join a caller's
  transaction on another path.

### `@TransactionalEventListener(AFTER_COMMIT)`

- Pros: separates publisher from side effect.
- Cons: has the same problem; a write there still needs `REQUIRES_NEW`.
- Recommended: No, not as a fix for this.

### Write inside the original transaction

- Pros: atomic, no second transaction.
- Cons: not possible here. The marker must be cleared only after the object is
  deleted, which must follow the commit. The preview refresh runs after commit to
  avoid a lock-order deadlock with kick, ban and leave.
- Recommended: No.

## 4. Implementation details

### Phase 1 - Replaced-original cleanup **Done**

`clearReplacedOriginalObjectKey` uses `REQUIRES_NEW`. Test:
`ReplacedOriginalObjectCleanupIntegrationTest`.

### Phase 2 - Group preview refresh **Done**

`refreshGroupLatestMessage` uses `REQUIRES_NEW`. Test:
`MessageServiceIntegrationTest.refreshGroupLatestMessage_afterCommit_rewritesPreview`.
See `05_GROUP_LATEST_MESSAGE_UPDATE_STRATEGY.md`.

Rollout: no migration. Previews already stale stay that way until the group gets
a new message.

### Phase 3 - Refresh after the moderation returns **Done**

Moderation no longer refreshes from an after-commit callback.
`MessageModerationService` commits through a `TransactionTemplate`, then calls
the refresh, so a request never holds one connection while waiting for a second.

The refresh also changed:

- It locks the group row (`findByIdForUpdate`) before reading, so overlapping
  refreshes of one group run one at a time. An edit can no longer write its text
  over a later delete.
- It reloads the latest message. With open-in-view, which is on by default here,
  the refresh shares the request's persistence context and could otherwise read
  a copy loaded before the lock.

The lock briefly blocks new messages in the same group, because inserting one
needs a shared lock on the group row.

Tests: `MessageModerationIntegrationTest` covers the single free connection and
the stale copy. `MessageServiceTest` checks that the lock comes before the read.
Overlapping requests have not been reproduced against Postgres.

## 5. Other after-commit actions

Checked on 2026-12-10. The rest publish to WebSocket/RabbitMQ or only read:
membership and profile publishers, final media message publish, processed media
republish, and media-processing enqueue.

## 6. Side effects of `REQUIRES_NEW`

**A second database connection.** The first one is normally still held while an
after-commit callback runs, so such a request can need two at once. If many run
together, they can each hold one and wait for another until the connection
timeout. The pool is not configured here, so Hikari's default of 10 applies.
Replaced-original cleanup still has this shape. Moderation no longer does
(Phase 3).

**Independent commit.** Called from inside an active transaction, the method
would commit even if the caller rolls back, would not see the caller's
uncommitted changes, and could block on rows the caller has locked. Today
`refreshGroupLatestMessage` is only called with no active transaction, and
`clearReplacedOriginalObjectKey` after commit or from the sweep with no
transaction. Check this before adding a caller.

**Not atomic with the original change.** If the second transaction fails, the
first stays committed. The cleanup is retried by the sweep. The preview refresh
has no retry.

## 7. Lesson (look back here)

- A method that writes and is called from `AfterCommit` needs `REQUIRES_NEW`.
- Reads work there without it, which makes the problem easy to miss.
- Do not rely on an exception to reveal it. A bulk update throws, but an entity
  `save()` that joins the finished transaction is expected to lose the change
  without any error. This follows from how flushing works and has not been
  tested in this project.
- Mocked unit tests cannot catch it. Test with a real repository, a real
  transaction and `@Transactional(propagation = NOT_SUPPORTED)` on the test.
- Self-invocation skips the proxy, so `REQUIRES_NEW` has no effect when a class
  calls its own method.

## 8. Future Higher-Scale Path

If a lost update after commit becomes unacceptable, record the work in an outbox
row inside the original transaction and let a retrying worker apply it.
