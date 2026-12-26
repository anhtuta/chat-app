import React from "react";
import { Checkbox } from "@mui/material";
import { getAvatarTint } from "../theme/avatarTints";
import type { SelectableUser } from "../types/groups";
import InitialsAvatar from "./InitialsAvatar";
import "./PeopleCheckList.css";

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
    <div className="people-check-list-wrapper">
      {users.map((user) => {
        const isSelected = selectedUserIds.includes(user.id);
        const name = user.fullname || user.username;
        return (
          <label key={user.id} className={`people-check-list-item ${isSelected ? "selected" : ""}`}>
            <Checkbox
              checked={isSelected}
              disabled={isFull && !isSelected}
              onChange={() => onToggle(user.id)}
              size="small"
            />
            <InitialsAvatar name={name} tint={getAvatarTint(user.username)} shape="round" size={32} />
            <span className="people-check-list-text">
              <span className="people-check-list-name">{name}</span>
              <span className="people-check-list-username">@{user.username}</span>
            </span>
          </label>
        );
      })}
    </div>
  );
}

export default PeopleCheckList;
