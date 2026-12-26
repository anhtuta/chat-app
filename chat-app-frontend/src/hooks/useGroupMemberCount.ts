import { useEffect, useState } from "react";
import { getGroupMembers } from "../services/api";

// Module level, because ChatPage remounts when the user switches chats. It lets a reopened chat show
// its last known count while the new one loads.
const countByGroupId = new Map<number, number>();

/** Call this when a user signs in, so they never see counts loaded by the previous account. */
export function clearGroupMemberCounts(): void {
  countByGroupId.clear();
}

interface UseGroupMemberCountOptions {
  /** Null in the public chat, which has no member list. */
  groupId: number | null;
  /** False while the history loads, so opening a chat sends one request and not two. */
  enabled: boolean;
  /** The count is read again when this changes. */
  revision: number | null;
}

/** The group's member count, or null while it is unknown. */
export function useGroupMemberCount({ groupId, enabled, revision }: UseGroupMemberCountOptions): number | null {
  const [loaded, setLoaded] = useState<{ groupId: number; count: number } | null>(null);

  useEffect(() => {
    if (groupId === null || !enabled) {
      return;
    }

    let canceled = false;
    getGroupMembers(groupId, { size: 1 })
      .then(({ totalElements }) => {
        if (!canceled) {
          countByGroupId.set(groupId, totalElements);
          setLoaded({ groupId, count: totalElements });
        }
      })
      .catch((error) => {
        console.error("Error loading the member count:", error);
      });

    return () => {
      canceled = true;
    };
  }, [groupId, enabled, revision]);

  if (groupId === null) {
    return null;
  }
  return loaded?.groupId === groupId ? loaded.count : countByGroupId.get(groupId) ?? null;
}
