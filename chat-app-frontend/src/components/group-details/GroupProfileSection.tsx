import React, { useId } from "react";
import { Button, OutlinedInput } from "@mui/material";
import { isAllowedMaxMembersInput } from "../../utils/groupMemberLimit";

interface GroupProfileSectionProps {
  groupName: string;
  description: string;
  maxMembersInput: string;
  canManageGroupDetails: boolean;
  canSave: boolean;
  isSaving: boolean;
  isSaved: boolean;
  onGroupNameChange: (value: string) => void;
  onDescriptionChange: (value: string) => void;
  onMaxMembersChange: (value: string) => void;
  onSave: () => void;
}

function GroupProfileSection({
  groupName,
  description,
  maxMembersInput,
  canManageGroupDetails,
  canSave,
  isSaving,
  isSaved,
  onGroupNameChange,
  onDescriptionChange,
  onMaxMembersChange,
  onSave,
}: GroupProfileSectionProps) {
  const id = useId();
  const isDisabled = !canManageGroupDetails || isSaving;

  const handleSubmit = (event: React.FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (canSave) {
      onSave();
    }
  };

  let saveLabel = "Save changes";
  if (isSaving) {
    saveLabel = "Saving...";
  } else if (isSaved) {
    saveLabel = "Saved";
  }

  return (
    <div className="group-profile-section-wrapper">
      <form onSubmit={handleSubmit}>
        <div>
          <label htmlFor={`${id}-name`}>Name</label>
          <OutlinedInput
            id={`${id}-name`}
            value={groupName}
            onChange={(event) => onGroupNameChange(event.target.value)}
            disabled={isDisabled}
            fullWidth
            size="small"
          />
        </div>
        <div>
          <label htmlFor={`${id}-description`}>Description</label>
          <OutlinedInput
            id={`${id}-description`}
            value={description}
            onChange={(event) => onDescriptionChange(event.target.value)}
            disabled={isDisabled}
            placeholder={canManageGroupDetails ? "What is this group for?" : "No description"}
            multiline
            minRows={3}
            maxRows={8}
            fullWidth
            size="small"
          />
        </div>
        <div>
          <label htmlFor={`${id}-limit`}>Member limit</label>
          <OutlinedInput
            id={`${id}-limit`}
            type="number"
            value={maxMembersInput}
            onChange={(event) => {
              const next = event.target.value;
              if (isAllowedMaxMembersInput(next)) {
                onMaxMembersChange(next);
              }
            }}
            onKeyDown={(event) => {
              if (["e", "E", "+", "-", "."].includes(event.key)) {
                event.preventDefault();
              }
            }}
            inputProps={{ min: 0, step: 1, inputMode: "numeric" }}
            placeholder="No limit"
            disabled={isDisabled}
            size="small"
            className="group-profile-section-limit"
          />
          {canManageGroupDetails ? (
            <p className="group-details-muted">
              Leave blank for no limit. A limit below the current member count removes nobody, but blocks new members.
            </p>
          ) : null}
        </div>
        {canManageGroupDetails ? (
          <Button type="submit" variant="contained" disabled={!canSave} className="group-profile-section-save">
            {saveLabel}
          </Button>
        ) : null}
      </form>
    </div>
  );
}

export default GroupProfileSection;
