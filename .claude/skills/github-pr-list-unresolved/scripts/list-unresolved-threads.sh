#!/usr/bin/env bash
# List unresolved PR review threads (path, line, id, first line of body).
set -euo pipefail
owner="${1:?owner}"
repo="${2:?repo}"
number="${3:?pr_number}"

gh api graphql -f query='
query($owner:String!,$repo:String!,$number:Int!) {
  repository(owner:$owner,name:$repo) {
    pullRequest(number:$number) {
      title
      url
      baseRefName
      headRefName
      reviewThreads(first:100) {
        totalCount
        nodes {
          id
          isResolved
          isOutdated
          path
          line
          comments(first:1) {
            nodes { author { login } body }
          }
        }
      }
    }
  }
}' -f owner="$owner" -f repo="$repo" -F number="$number" \
  --jq '
    .data.repository.pullRequest as $pr |
    "PR: \($pr.title)\nURL: \($pr.url)\n\($pr.baseRefName) <- \($pr.headRefName)\n",
    "Unresolved: \( [$pr.reviewThreads.nodes[] | select(.isResolved==false)] | length ) / \($pr.reviewThreads.totalCount)\n",
    (
      $pr.reviewThreads.nodes[]
      | select(.isResolved==false)
      | [
          .id,
          (if .isOutdated then "outdated" else "current" end),
          .path,
          (.line // "-"),
          (.comments.nodes[0].body | split("\n")[0])
        ]
      | @tsv
    )
  '