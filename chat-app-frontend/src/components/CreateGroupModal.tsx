import React, { useEffect, useId, useState } from "react";
import {
  Alert,
  Button,
  Checkbox,
  Chip,
  CircularProgress,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  FormControlLabel,
  IconButton,
  OutlinedInput,
} from "@mui/material";
import CloseIcon from "@mui/icons-material/Close";
import { getUsers, createGroup } from "../services/api";
import type { ChatGroup, SelectableUser } from "../types/groups";
import { toUserErrorMessage } from "../utils/apiError";
import {
  GROUP_MEMBER_LIMIT_REACHED_MESSAGE,
  isAllowedMaxMembersInput,
  isUnlimitedMaxMembers,
  parseMaxMembersInput,
} from "../utils/groupMemberLimit";
import PeopleCheckList from "./PeopleCheckList";
import "./CreateGroupModal.css";

// The backend's limits (CreateGroupRequest).
const MAX_NAME_LENGTH = 200;
const MAX_DESCRIPTION_LENGTH = 1000;

interface CreateGroupModalProps {
  onClose: () => void;
  onGroupCreated: (group: ChatGroup) => void;
}

function CreateGroupModal({ onClose, onGroupCreated }: CreateGroupModalProps) {
  const id = useId();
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
      <Dialog open={true} onClose={onClose} maxWidth="sm" fullWidth aria-labelledby={`${id}-title`}>
        <DialogTitle id={`${id}-title`} className="create-group-title">
          New group
          <IconButton onClick={onClose} title="Close" aria-label="Close">
            <CloseIcon fontSize="small" />
          </IconButton>
        </DialogTitle>
        <DialogContent>
          <form id={`${id}-form`} className="create-group-form" onSubmit={handleSubmit}>
            {error && <Alert severity="error">{error}</Alert>}

            <div>
              <label htmlFor={`${id}-name`}>Group name</label>
              <OutlinedInput
                id={`${id}-name`}
                placeholder="e.g. Release 2.5"
                value={groupName}
                onChange={(e) => setGroupName(e.target.value)}
                inputProps={{ maxLength: MAX_NAME_LENGTH }}
                fullWidth
                size="small"
              />
            </div>

            <div>
              <label htmlFor={`${id}-description`}>
                Description <span className="create-group-optional">(optional)</span>
              </label>
              <OutlinedInput
                id={`${id}-description`}
                placeholder="What is this group for?"
                value={description}
                onChange={(e) => setDescription(e.target.value)}
                inputProps={{ maxLength: MAX_DESCRIPTION_LENGTH }}
                multiline
                minRows={2}
                maxRows={5}
                fullWidth
                size="small"
              />
            </div>

            <div>
              <label htmlFor={`${id}-limit`}>Member limit</label>
              <div className="create-group-limit">
                <OutlinedInput
                  id={`${id}-limit`}
                  type="number"
                  placeholder={isUnlimited ? "No limit" : "e.g. 50"}
                  value={isUnlimited ? "" : maxMembersInput}
                  onChange={(e) => {
                    if (isAllowedMaxMembersInput(e.target.value)) {
                      setMaxMembersInput(e.target.value);
                    }
                  }}
                  onKeyDown={(event) => {
                    if (["e", "E", "+", "-", "."].includes(event.key)) {
                      event.preventDefault();
                    }
                  }}
                  inputProps={{ min: 1, step: 1, inputMode: "numeric" }}
                  disabled={isUnlimited}
                  fullWidth
                  size="small"
                />
                <FormControlLabel
                  control={
                    <Checkbox
                      checked={isUnlimited}
                      onChange={(e) => setIsUnlimited(e.target.checked)}
                      size="small"
                    />
                  }
                  label="No limit"
                />
              </div>
              {isOverLimit ? (
                <p className="create-group-hint" role="alert">
                  {selectedUserIds.length} selected and you make {selectedUserIds.length + 1}, over the limit of{" "}
                  {maxMembers}.
                </p>
              ) : null}
            </div>

            <div>
              <div className="create-group-people-header">
                <label htmlFor={`${id}-search`}>Add people</label>
                <span>{selectedUserIds.length} selected</span>
              </div>
              {selectedUsers.length ? (
                <div className="create-group-chips">
                  {selectedUsers.map((user) => {
                    const name = user.fullname || user.username;
                    return (
                      <Chip
                        key={user.id}
                        label={name}
                        onDelete={() => toggleUser(user.id)}
                        deleteIcon={
                          <button type="button" title={`Remove ${name}`} aria-label={`Remove ${name}`}>
                            <CloseIcon />
                          </button>
                        }
                      />
                    );
                  })}
                </div>
              ) : null}
              <OutlinedInput
                id={`${id}-search`}
                placeholder="Search by name or username"
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                onKeyDown={(event) => {
                  // Enter in the search box must not create the group.
                  if (event.key === "Enter") {
                    event.preventDefault();
                  }
                }}
                fullWidth
                size="small"
                className="create-group-search"
              />
              {users.length > 0 && matchingUsers.length === 0 ? (
                <p className="create-group-no-match" role="status">
                  No people match “{search.trim()}”
                </p>
              ) : (
                <PeopleCheckList users={matchingUsers} selectedUserIds={selectedUserIds} onToggle={toggleUser} />
              )}
            </div>
          </form>
        </DialogContent>
        <DialogActions className="create-group-actions">
          <Button onClick={onClose} disabled={isLoading} variant="outlined">
            Cancel
          </Button>
          {/* The title sits on a span because a disabled button shows no tooltip. */}
          <span title={blockedReason || undefined}>
            <Button
              type="submit"
              form={`${id}-form`}
              disabled={isLoading || Boolean(blockedReason)}
              variant="contained"
            >
              {isLoading ? (
                <>
                  <CircularProgress size={20} color="inherit" sx={{ mr: 1 }} />
                  Creating...
                </>
              ) : (
                "Create group"
              )}
            </Button>
          </span>
        </DialogActions>
      </Dialog>
    </div>
  );
}

export default CreateGroupModal;
