import React, { useEffect, useRef, useState } from "react";
import { addGroupMembers, getAddableGroupUsers } from "../../services/api";
import type { SelectableUser } from "../../types/groups";
import { GROUP_MEMBER_LIMIT_REACHED_MESSAGE } from "../../utils/groupMemberLimit";
import PeopleCheckList from "../PeopleCheckList";
import { Alert } from "../ui/Alert";
import { Button } from "../ui/Button";
import { Dialog } from "../ui/Dialog";
import { HelpText } from "../ui/HelpText";
import { Spinner } from "../ui/Spinner";
import { TextField } from "../ui/TextField";

const SEARCH_DEBOUNCE_MS = 400;
const ADDABLE_USERS_CAP = 500;

interface AddGroupMemberDialogProps {
  open: boolean;
  groupId: number | string;
  remainingSeats?: number | null;
  onClose: () => void;
  onMembersAdded: () => void;
}

function AddGroupMemberDialog({
  open,
  groupId,
  remainingSeats = null,
  onClose,
  onMembersAdded,
}: AddGroupMemberDialogProps) {
  const [searchInput, setSearchInput] = useState("");
  const [debouncedSearch, setDebouncedSearch] = useState("");
  const [users, setUsers] = useState<SelectableUser[]>([]);
  const [selectedUserIds, setSelectedUserIds] = useState<number[]>([]);
  const [isLoadingUsers, setIsLoadingUsers] = useState(false);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [error, setError] = useState("");
  const requestIdRef = useRef(0);

  useEffect(() => {
    if (!open) {
      setSearchInput("");
      setDebouncedSearch("");
      setUsers([]);
      setSelectedUserIds([]);
      setError("");
      return;
    }

    const timeoutId = window.setTimeout(() => {
      setDebouncedSearch(searchInput.trim());
    }, SEARCH_DEBOUNCE_MS);
    return () => window.clearTimeout(timeoutId);
  }, [open, searchInput]);

  useEffect(() => {
    if (!open) {
      return;
    }

    let isCancelled = false;
    const requestId = ++requestIdRef.current;
    setIsLoadingUsers(true);
    setError("");

    getAddableGroupUsers(groupId, { q: debouncedSearch })
      .then((nextUsers) => {
        if (isCancelled || requestId !== requestIdRef.current) {
          return;
        }
        setUsers(nextUsers || []);
      })
      .catch((nextError: unknown) => {
        if (isCancelled || requestId !== requestIdRef.current) {
          return;
        }
        console.error("Error loading addable users:", nextError);
        setError(toErrorMessage(nextError, "Failed to load users"));
      })
      .finally(() => {
        if (!isCancelled && requestId === requestIdRef.current) {
          setIsLoadingUsers(false);
        }
      });

    return () => {
      isCancelled = true;
    };
  }, [debouncedSearch, groupId, open]);

  const toggleUser = (userId: number) => {
    setSelectedUserIds((previous) => {
      if (previous.includes(userId)) {
        return previous.filter((id) => id !== userId);
      }
      if (remainingSeats !== null && previous.length >= remainingSeats) {
        return previous;
      }
      return [...previous, userId];
    });
  };

  const selectionAtSeatCap = remainingSeats !== null && selectedUserIds.length >= remainingSeats;

  let addLabel = "Add";
  if (isSubmitting) {
    addLabel = "Adding...";
  } else if (selectedUserIds.length) {
    addLabel = `Add ${selectedUserIds.length} ${selectedUserIds.length === 1 ? "person" : "people"}`;
  }

  const handleSubmit = async () => {
    if (!selectedUserIds.length) {
      setError("Select at least one person to add");
      return;
    }
    if (remainingSeats !== null && selectedUserIds.length > remainingSeats) {
      setError(GROUP_MEMBER_LIMIT_REACHED_MESSAGE);
      return;
    }

    setIsSubmitting(true);
    setError("");

    try {
      await addGroupMembers(groupId, selectedUserIds);
      onMembersAdded();
      onClose();
    } catch (submitError: unknown) {
      console.error("Error adding group members:", submitError);
      setError(toErrorMessage(submitError, "Failed to add group members"));
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <div className="add-group-member-dialog-wrapper">
      <Dialog
        open={open}
        title="Add people"
        onClose={isSubmitting ? undefined : onClose}
        size="medium"
        isForm
        actions={
          <>
            <Button variant="outlined" onClick={onClose} disabled={isSubmitting}>
              Cancel
            </Button>
            <Button
              onClick={handleSubmit}
              disabled={isLoadingUsers || isSubmitting || selectedUserIds.length === 0 || remainingSeats === 0}
            >
              {addLabel}
            </Button>
          </>
        }
      >
        <div className="flex flex-col gap-4">
          {error ? <Alert tone="error">{error}</Alert> : null}

          {remainingSeats !== null ? (
            <Alert tone={remainingSeats === 0 ? "warning" : "info"}>
              {remainingSeats === 0
                ? GROUP_MEMBER_LIMIT_REACHED_MESSAGE
                : `${remainingSeats} seat${remainingSeats === 1 ? "" : "s"} left. The server still enforces the limit.`}
            </Alert>
          ) : null}

          <TextField
            label="Search people"
            placeholder="Name or username"
            value={searchInput}
            onChange={setSearchInput}
            disabled={isSubmitting}
          />

          {isLoadingUsers ? (
            <Spinner isCentered />
          ) : users.length ? (
            <div>
              <PeopleCheckList
                users={users}
                selectedUserIds={selectedUserIds}
                isFull={selectionAtSeatCap}
                onToggle={toggleUser}
              />
              {users.length >= ADDABLE_USERS_CAP ? (
                <HelpText>
                  Showing first {ADDABLE_USERS_CAP} matches. Refine your search to narrow results.
                </HelpText>
              ) : null}
            </div>
          ) : (
            <HelpText>{debouncedSearch ? "No people match your search." : "Nobody else can be added."}</HelpText>
          )}
        </div>
      </Dialog>
    </div>
  );
}

function toErrorMessage(error: unknown, fallbackMessage: string): string {
  return error instanceof Error ? error.message : fallbackMessage;
}

export default AddGroupMemberDialog;
