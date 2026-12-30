import React from "react";
import { getAvatarTint } from "../theme/avatarTints";
import type { SelectableUser } from "../types/groups";
import InitialsAvatar from "./InitialsAvatar";
import { Checkbox } from "./ui/Checkbox";

interface PeopleCheckListProps {
  users: SelectableUser[];
  selectedUserIds: number[];
  /** True when no more people can be selected. Selected people can still be removed. */
  isFull?: boolean;
  onToggle: (userId: number) => void;
}

/** A scrollable list of people with checkboxes. */
function PeopleCheckList({ users, selectedUserIds, isFull = false, onToggle }: PeopleCheckListProps) {
  return (
    <div className="people-check-list-wrapper max-h-63 overflow-y-auto">
      {users.map((user) => {
        const isSelected = selectedUserIds.includes(user.id);
        const name = user.fullname || user.username;
        return (
          <label
            key={user.id}
            className={`flex cursor-pointer items-center gap-5 rounded-control px-3 py-1.5 ${isSelected ? "bg-selection-bg text-on-selection" : "hover:bg-surface-hover"}`}
          >
            <Checkbox checked={isSelected} disabled={isFull && !isSelected} onChange={() => onToggle(user.id)} />
            <InitialsAvatar name={name} tint={getAvatarTint(user.username)} shape="round" size={32} />
            <span className="flex min-w-0 flex-col">
              <span className="text-sm/[17px] font-medium">{name}</span>
              <span className={`text-xs/[15px] ${isSelected ? "" : "text-text-muted"}`}>@{user.username}</span>
            </span>
          </label>
        );
      })}
    </div>
  );
}

export default PeopleCheckList;
