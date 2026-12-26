import React, { memo } from "react";
import { ListItemButton } from "@mui/material";
import InitialsAvatar from "../InitialsAvatar";
import { getAvatarTint, PUBLIC_CHAT_TINT } from "../../theme/avatarTints";
import { formatAbsoluteTimeVi, formatChatListTime } from "../../utils/dateUtils";

export type ChatRouteId = "public" | number;

interface SidebarGroupItemProps {
  id: ChatRouteId;
  name: string;
  preview: string;
  latestMessageAt?: string | null;
  unreadCount: number;
  selected: boolean;
  /** Must be stable, or every row re-renders. */
  onSelect: (id: ChatRouteId) => void;
  /** Gives the list the row's element for its reorder animation. Must be stable. */
  registerRow: (id: ChatRouteId, element: HTMLElement | null) => void;
}

function SidebarGroupItem({
  id,
  name,
  preview,
  latestMessageAt,
  unreadCount,
  selected,
  onSelect,
  registerRow,
}: SidebarGroupItemProps) {
  return (
    <div className="sidebar-group-item-wrapper" ref={(element) => registerRow(id, element)}>
      <ListItemButton
        selected={selected}
        aria-current={selected ? "page" : undefined}
        onClick={() => onSelect(id)}
        className="sidebar-group-item"
      >
        <InitialsAvatar name={name} tint={id === "public" ? PUBLIC_CHAT_TINT : getAvatarTint(id)} />
        <span className="sidebar-group-item-text">
          <span className="sidebar-group-item-line">
            <span className="sidebar-group-item-name" title={name}>{name}</span>
            {latestMessageAt ? (
              <time
                className="sidebar-group-item-time"
                dateTime={latestMessageAt}
                title={formatAbsoluteTimeVi(latestMessageAt)}
              >
                {formatChatListTime(latestMessageAt)}
              </time>
            ) : null}
          </span>
          <span className="sidebar-group-item-line">
            <span className="sidebar-group-item-preview">{preview}</span>
            {unreadCount > 0 ? <span className="sidebar-badge">{unreadCount}</span> : null}
          </span>
        </span>
      </ListItemButton>
    </div>
  );
}

export default memo(SidebarGroupItem);
