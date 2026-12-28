import React, { useEffect, useId, useState } from "react";
import { getUsers, createGroup } from "../services/api";
import type { ChatGroup, SelectableUser } from "../types/groups";
import { toUserErrorMessage } from "../utils/apiError";
import {
  GROUP_MEMBER_LIMIT_REACHED_MESSAGE,
  isUnlimitedMaxMembers,
  parseMaxMembersInput,
} from "../utils/groupMemberLimit";
import MemberLimitField from "./MemberLimitField";
import PeopleCheckList from "./PeopleCheckList";
import { Alert } from "./ui/Alert";
import { Button } from "./ui/Button";
import { Checkbox } from "./ui/Checkbox";
import { Chip } from "./ui/Chip";
import { Dialog } from "./ui/Dialog";
import { TextField } from "./ui/TextField";

// The backend's limits (CreateGroupRequest).
const MAX_NAME_LENGTH = 200;
const MAX_DESCRIPTION_LENGTH = 1000;

interface CreateGroupModalProps {
  onClose: () => void;
  onGroupCreated: (group: ChatGroup) => void;
}

function CreateGroupModal({ onClose, onGroupCreated }: CreateGroupModalProps) {
  const formId = useId();
  const [groupName, setGroupName] = useState("");
  const [description, setDescription] = useState("");
  const [isUnlimited, setIsUnlimited] = useState(true);
  const [maxMembersInput, setMaxMembersInput] = useState("");
  const [users, setUsers] = useState<SelectableUser[]>([]);
  const [selectedUserIds, setSelectedUserIds] = useState<number[]>([]);
  const [search, setSearch] = useState("");
  const [isLoading, setIsLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    loadUsers();
  }, []);

  const loadUsers = async () => {
    try {
      const usersData = await getUsers();
      setUsers(usersData);
    } catch (error) {
      console.error("Error loading users:", error);
      setError(toUserErrorMessage(error, "Error loading users"));
    }
  };

  const toggleUser = (userId: number) => {
    setSelectedUserIds((prev) =>
      prev.includes(userId) ? prev.filter((id) => id !== userId) : [...prev, userId],
    );
  };

  const query = search.trim().toLowerCase();
  const matchingUsers = users.filter(
    (user) => user.username.toLowerCase().includes(query) || user.fullname?.toLowerCase().includes(query),
  );
  const selectedUsers = users.filter((user) => selectedUserIds.includes(user.id));

  const parsedMaxMembers = parseMaxMembersInput(isUnlimited ? "" : maxMembersInput);
  const maxMembers = parsedMaxMembers.ok ? parsedMaxMembers.value : null;
  const isLimitMissing = !isUnlimited && isUnlimitedMaxMembers(maxMembers);
  // The creator is a member too.
  const isOverLimit = maxMembers !== null && maxMembers > 0 && selectedUserIds.length + 1 > maxMembers;

  let blockedReason = "";
  if (!groupName.trim()) {
    blockedReason = "Add a group name";
  } else if (selectedUserIds.length === 0) {
    blockedReason = "Select at least one person";
  } else if (isLimitMissing) {
    blockedReason = "Enter a member limit";
  } else if (isOverLimit) {
    blockedReason = GROUP_MEMBER_LIMIT_REACHED_MESSAGE;
  }

  const handleSubmit = async (e: React.SyntheticEvent) => {
    e.preventDefault();
    if (blockedReason || isLoading) {
      return;
    }

    setError(null);
    setIsLoading(true);
    try {
      const newGroup = await createGroup(
        groupName.trim(),
        selectedUserIds,
        description.trim() || undefined,
        maxMembers,
      );
      onGroupCreated(newGroup);
      onClose();
    } catch (err) {
      console.error("Error creating group:", err);
      setError(toUserErrorMessage(err, "Error creating group"));
    } finally {
      setIsLoading(false);
    }
  };

  return (
    <div className="create-group-modal-wrapper">
      <Dialog
        open
        title="New group"
        onClose={onClose}
        size="medium"
        isForm
        actions={
          <>
            <Button onClick={onClose} disabled={isLoading} variant="outlined">
              Cancel
            </Button>
            {/* The title sits on a span because a disabled button shows no tooltip. */}
            <span title={blockedReason || undefined}>
              <Button type="submit" form={formId} disabled={isLoading || Boolean(blockedReason)}>
                {isLoading ? "Creating..." : "Create group"}
              </Button>
            </span>
          </>
        }
      >
        <form id={formId} className="flex flex-col gap-4.5" onSubmit={handleSubmit}>
          {error ? <Alert tone="error">{error}</Alert> : null}

          <TextField
            label="Group name"
            placeholder="e.g. Release 2.5"
            value={groupName}
            onChange={setGroupName}
            maxLength={MAX_NAME_LENGTH}
          />
          <TextField
            label="Description"
            isOptional
            placeholder="What is this group for?"
            value={description}
            onChange={setDescription}
            maxLength={MAX_DESCRIPTION_LENGTH}
            rows={{ min: 2, max: 5 }}
          />

          <div className="flex items-start gap-4">
            <div className="flex-1">
              <MemberLimitField
                placeholder={isUnlimited ? "No limit" : "e.g. 50"}
                value={isUnlimited ? "" : maxMembersInput}
                onChange={setMaxMembersInput}
                min={1}
                disabled={isUnlimited}
                hint={
                  isOverLimit
                    ? {
                        tone: "error",
                        text: `${selectedUserIds.length} selected and you make ${selectedUserIds.length + 1}, over the limit of ${maxMembers}.`,
                      }
                    : null
                }
              />
            </div>
            {/* The top margin is the height of the field's label, so the checkbox lines up with the input. */}
            <label className="mt-[23px] flex h-11 cursor-pointer items-center gap-2.5">
              <Checkbox checked={isUnlimited} onChange={(event) => setIsUnlimited(event.target.checked)} />
              No limit
            </label>
          </div>

          <div>
            <div className="mb-1.5 flex items-baseline justify-between text-sm/[17px] font-semibold">
              {/* The search field below has the same label for screen readers. */}
              <span aria-hidden="true">Add people</span>
              <span className="text-[13px] font-normal text-text-muted">{selectedUserIds.length} selected</span>
            </div>
            {selectedUsers.length ? (
              <div className="mb-2.5 flex max-h-26 flex-wrap gap-1.5 overflow-y-auto">
                {selectedUsers.map((user) => (
                  <Chip key={user.id} label={user.fullname || user.username} onRemove={() => toggleUser(user.id)} />
                ))}
              </div>
            ) : null}
            <div className="relative mb-1.5">
              <TextField
                label="Add people"
                isLabelHidden
                placeholder="Search by name or username"
                value={search}
                onChange={setSearch}
                onKeyDown={(event) => {
                  // Enter in the search box must not create the group.
                  if (event.key === "Enter") {
                    event.preventDefault();
                  }
                }}
              />
            </div>
            {users.length > 0 && matchingUsers.length === 0 ? (
              <p className="mx-1 my-2 text-[13px] text-text-muted" role="status">
                No people match “{search.trim()}”
              </p>
            ) : (
              <PeopleCheckList users={matchingUsers} selectedUserIds={selectedUserIds} onToggle={toggleUser} />
            )}
          </div>
        </form>
      </Dialog>
    </div>
  );
}

export default CreateGroupModal;
