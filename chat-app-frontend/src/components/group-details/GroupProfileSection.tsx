import React from "react";
import MemberLimitField from "../MemberLimitField";
import { Button } from "../ui/Button";
import { HelpText } from "../ui/HelpText";
import { TextField } from "../ui/TextField";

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
      <form onSubmit={handleSubmit} className="flex flex-col gap-4">
        <TextField label="Name" value={groupName} onChange={onGroupNameChange} disabled={isDisabled} />
        <TextField
          label="Description"
          value={description}
          onChange={onDescriptionChange}
          disabled={isDisabled}
          placeholder={canManageGroupDetails ? "What is this group for?" : "No description"}
          rows={{ min: 3, max: 8 }}
        />
        <div>
          <div className="mb-1.5 w-35">
            <MemberLimitField
              value={maxMembersInput}
              onChange={onMaxMembersChange}
              min={0}
              placeholder="No limit"
              disabled={isDisabled}
            />
          </div>
          {canManageGroupDetails ? (
            <HelpText>
              Leave blank for no limit. A limit below the current member count removes nobody, but blocks new members.
            </HelpText>
          ) : null}
        </div>
        {canManageGroupDetails ? (
          <div className="self-end">
            <Button type="submit" disabled={!canSave}>
              {saveLabel}
            </Button>
          </div>
        ) : null}
      </form>
    </div>
  );
}

export default GroupProfileSection;
