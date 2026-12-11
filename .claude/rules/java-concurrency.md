---
paths:
  - "**/*.java"
---

# Avoid race conditions

Prefer atomic operations, locks or post-commit hooks over hope-and-retry.

- **No side effects before commit.** Don't publish to RabbitMQ/WebSocket, enqueue work or call `@Async` inside an uncommitted `@Transactional` method (`@Async` does not wait for commit). Use `AfterCommit.run(...)`, `@TransactionalEventListener(phase = AFTER_COMMIT)`, or commit in `REQUIRES_NEW` and trigger outside it.
- **DB writes after commit need `REQUIRES_NEW`.** Inside `AfterCommit.run(...)` or an `AFTER_COMMIT` listener, the default `@Transactional` joins the finished transaction: bulk updates throw and other changes can be silently lost. See `docs/records/bugs/45_AFTER_COMMIT_DATABASE_WRITES.md`.
- **No unguarded read-modify-write** on DB rows. Use one conditional `UPDATE ... WHERE` (e.g. `updateLatestMessageIfNewer`), `@Version`, or `SELECT ... FOR UPDATE`.
- **No check-then-act** (`if (!exists()) insert()`). Use a unique constraint and handle the conflict, `ON CONFLICT`, or a distributed lock.
- **No separate Redis GET then SET/DELETE** when correctness depends on the value. Use `INCR`, `DECR`, `setIfAbsent`, Lua or `WATCH`/`MULTI`. (DECR then DELETE at ≤ 0 is usually acceptable for refcounts.)
- **Shared in-memory state** needs `ConcurrentHashMap`, `synchronized` or per-key locks (see `GroupSummaryUpdatePublisher`).
- **Multiple instances:** `synchronized` covers one JVM only. Use a Redis/DB lock or make the operation idempotent.
- **Retried jobs, webhooks and uploads** must be idempotent (idempotency key, dedup table or status guard).
- **`@Transactional` self-invocation** skips the proxy. Call through another bean.
