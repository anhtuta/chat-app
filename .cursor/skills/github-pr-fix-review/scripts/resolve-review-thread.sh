#!/usr/bin/env bash
# Resolve a single GitHub PR review thread by id (PRRT_...).
set -euo pipefail
thread_id="${1:?thread_id PRRT_...}"

gh api graphql -f query='
mutation($id:ID!) {
  resolveReviewThread(input: { threadId: $id }) {
    thread { isResolved }
  }
}' -f id="$thread_id" --jq '.data.resolveReviewThread.thread.isResolved'