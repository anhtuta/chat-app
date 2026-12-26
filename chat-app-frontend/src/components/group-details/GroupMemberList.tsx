import React, { useEffect, useRef, useState } from "react";
import {
  Alert,
  Button,
  CircularProgress,
  OutlinedInput,
} from "@mui/material";
import { getGroupMembers } from "../../services/api";
import type { GroupMember } from "../../types/groups";
import { GROUP_ROLES } from "../../constant/groupRoles";
import GroupMemberListItem from "./GroupMemberListItem";
import AddGroupMemberDialog from "./AddGroupMemberDialog";
import {
  GROUP_MEMBER_LIMIT_REACHED_MESSAGE,
  isGroupAtOrOverMemberLimit,
  remainingMemberSeats,
} from "../../utils/groupMemberLimit";

const MEMBER_PAGE_SIZE = 100;
const SEARCH_DEBOUNCE_MS = 400;
const SCROLL_LOAD_THRESHOLD_PX = 48;

interface GroupMemberListProps {
  groupId: number | string | null | undefined;
  open: boolean;
  maxMembers?: number | null;
  currentUsername?: string | null;
  currentUserRole?: string | null;
  currentUserPermissions?: string[];
  roleChangeSignal?: number;
  /** Called when members were added or removed here. */
  onMembersChanged?: () => void;
  onMemberBanned?: () => void;
  onLeadershipTransferred?: () => void;
}

function GroupMemberList({
  groupId,
  open,
  maxMembers,
  currentUsername,
  currentUserRole,
  currentUserPermissions = [],
  roleChangeSignal = 0,
  onMembersChanged,
  onMemberBanned,
  onLeadershipTransferred,
}: GroupMemberListProps) {
  const [searchInput, setSearchInput] = useState("");
  const [debouncedSearch, setDebouncedSearch] = useState("");
  const [members, setMembers] = useState<GroupMember[]>([]);
  const [page, setPage] = useState(0);
  const [hasNext, setHasNext] = useState(false);
  const [totalElements, setTotalElements] = useState(0);
  const [rosterCount, setRosterCount] = useState(0);
  const [isLoading, setIsLoading] = useState(false);
  const [isLoadingMore, setIsLoadingMore] = useState(false);
  const [error, setError] = useState("");
  const [addDialogOpen, setAddDialogOpen] = useState(false);
  const [reloadToken, setReloadToken] = useState(0);
  const requestIdRef = useRef(0);
  const loadMoreInFlightRef = useRef(false);

  const canAddMembers = currentUserPermissions.includes("ADD_MEMBERS");

  useEffect(() => {
    const timeoutId = window.setTimeout(() => {
      setDebouncedSearch(searchInput.trim());
    }, SEARCH_DEBOUNCE_MS);
    return () => window.clearTimeout(timeoutId);
  }, [searchInput]);

  useEffect(() => {
    if (!open || groupId === null || groupId === undefined) {
      return;
    }

    let isCancelled = false;
    const requestId = ++requestIdRef.current;
    setIsLoading(true);
    setIsLoadingMore(false);
    loadMoreInFlightRef.current = false;
    setError("");
    setMembers([]);
    setPage(0);
    setHasNext(false);
    setTotalElements(0);
    setRosterCount(0);

    getGroupMembers(groupId, { q: debouncedSearch, page: 0, size: MEMBER_PAGE_SIZE })
      .then((response) => {
        if (isCancelled || requestId !== requestIdRef.current) {
          return;
        }
        setMembers(response.content || []);
        setPage(response.page ?? 0);
        setHasNext(Boolean(response.hasNext));
        setTotalElements(response.totalElements ?? 0);
        if (!debouncedSearch) {
          setRosterCount(response.totalElements ?? 0);
        }
      })
      .catch((nextError: unknown) => {
        if (isCancelled || requestId !== requestIdRef.current) {
          return;
        }
        console.error("Error loading group members:", nextError);
        setError(toErrorMessage(nextError, "Failed to load group members"));
      })
      .finally(() => {
        if (!isCancelled && requestId === requestIdRef.current) {
          setIsLoading(false);
        }
      });

    return () => {
      isCancelled = true;
    };
  }, [debouncedSearch, groupId, open, reloadToken, roleChangeSignal]);

  useEffect(() => {
    if (!open) {
      setSearchInput("");
      setDebouncedSearch("");
      setAddDialogOpen(false);
    }
  }, [open]);

  const loadNextPage = async () => {
    if (
      !open
      || groupId === null
      || groupId === undefined
      || !hasNext
      || isLoading
      || isLoadingMore
      || loadMoreInFlightRef.current
    ) {
      return;
    }

    loadMoreInFlightRef.current = true;
    const nextPage = page + 1;
    const requestId = ++requestIdRef.current;
    setIsLoadingMore(true);
    setError("");

    try {
      const response = await getGroupMembers(groupId, {
        q: debouncedSearch,
        page: nextPage,
        size: MEMBER_PAGE_SIZE,
      });
      if (requestId !== requestIdRef.current) {
        return;
      }
      setMembers((previous) => [...previous, ...(response.content || [])]);
      setPage(response.page ?? nextPage);
      setHasNext(Boolean(response.hasNext));
      setTotalElements(response.totalElements ?? 0);
    } catch (nextError: unknown) {
      if (requestId !== requestIdRef.current) {
        return;
      }
      console.error("Error loading more group members:", nextError);
      setError(toErrorMessage(nextError, "Failed to load more group members"));
    } finally {
      if (requestId === requestIdRef.current) {
        setIsLoadingMore(false);
      }
      loadMoreInFlightRef.current = false;
    }
  };

  const handleScroll = (event: React.UIEvent<HTMLDivElement>) => {
    const target = event.currentTarget;
    const distanceFromBottom = target.scrollHeight - target.scrollTop - target.clientHeight;
    if (distanceFromBottom <= SCROLL_LOAD_THRESHOLD_PX) {
      void loadNextPage();
    }
  };

  const refreshMembers = () => {
    setReloadToken((previous) => previous + 1);
    onMembersChanged?.();
  };

  const removeMember = (userId: number) => {
    setMembers((previous) => previous.filter((item) => item.userId !== userId));
    setTotalElements((previous) => Math.max(0, previous - 1));
    setRosterCount((previous) => Math.max(0, previous - 1));
    onMembersChanged?.();
  };

  const atMemberLimit = isGroupAtOrOverMemberLimit(rosterCount, maxMembers);
  const remainingSeats = remainingMemberSeats(rosterCount, maxMembers);
  const addButtonTitle = atMemberLimit
    ? GROUP_MEMBER_LIMIT_REACHED_MESSAGE
    : "Add people";

  let summary = "Loading members";
  if (!isLoading) {
    summary = debouncedSearch ? `${totalElements} found` : `${totalElements} in this group`;
    if (atMemberLimit) {
      summary += ` · ${GROUP_MEMBER_LIMIT_REACHED_MESSAGE}`;
    } else if (remainingSeats !== null && !debouncedSearch) {
      summary += ` · ${remainingSeats} seat${remainingSeats === 1 ? "" : "s"} left`;
    }
  }

  return (
    <div className="group-member-list-wrapper">
      <div className="group-member-list-toolbar">
        <OutlinedInput
          value={searchInput}
          onChange={(event) => setSearchInput(event.target.value)}
          placeholder="Search members"
          inputProps={{ "aria-label": "Search members" }}
          fullWidth
          size="small"
        />
        {canAddMembers && groupId !== null && groupId !== undefined ? (
          <Button
            variant="contained"
            onClick={() => setAddDialogOpen(true)}
            disabled={atMemberLimit}
            title={addButtonTitle}
          >
            Add people
          </Button>
        ) : null}
      </div>
      <p className="group-details-muted" role="status">{summary}</p>

      {error ? <Alert severity="error">{error}</Alert> : null}

      {isLoading ? (
        <div className="group-details-spinner">
          <CircularProgress size={24} />
        </div>
      ) : (
        <div onScroll={handleScroll} className="group-member-list-scroll">
          <ul>
            {members.map((member) => (
              <li key={member.userId}>
                <GroupMemberListItem
                  groupId={groupId as number | string}
                  member={member}
                  currentUsername={currentUsername}
                  currentUserRole={currentUserRole}
                  currentUserPermissions={currentUserPermissions}
                  onMemberKickedOut={removeMember}
                  onMemberBanned={(userId) => {
                    removeMember(userId);
                    onMemberBanned?.();
                  }}
                  onMemberRoleUpdated={(updatedMember) => {
                    setMembers((previous) =>
                      previous.map((item) =>
                        item.userId === updatedMember.userId
                          ? { ...item, ...updatedMember }
                          : item,
                      ),
                    );
                  }}
                  onLeadershipTransferred={(newLeaderUserId) => {
                    setMembers((previous) =>
                      previous.map((item) => {
                        if (item.userId === newLeaderUserId) {
                          return { ...item, role: GROUP_ROLES.LEADER };
                        }
                        if (currentUsername && item.username === currentUsername) {
                          return { ...item, role: GROUP_ROLES.MEMBER };
                        }
                        return item;
                      }),
                    );
                    onLeadershipTransferred?.();
                  }}
                  onError={setError}
                />
              </li>
            ))}
          </ul>
          {!members.length ? (
            <p className="group-details-muted group-details-empty">
              <strong>{debouncedSearch ? `No members match “${debouncedSearch}”` : "No members found"}</strong>
              {debouncedSearch ? "Search covers names and usernames." : null}
            </p>
          ) : null}
          {isLoadingMore ? (
            <div className="group-details-spinner">
              <CircularProgress size={20} />
            </div>
          ) : null}
        </div>
      )}

      {groupId !== null && groupId !== undefined ? (
        <AddGroupMemberDialog
          open={addDialogOpen}
          groupId={groupId}
          remainingSeats={remainingSeats}
          onClose={() => setAddDialogOpen(false)}
          onMembersAdded={refreshMembers}
        />
      ) : null}
    </div>
  );
}

function toErrorMessage(error: unknown, fallbackMessage: string): string {
  return error instanceof Error ? error.message : fallbackMessage;
}

export default GroupMemberList;
