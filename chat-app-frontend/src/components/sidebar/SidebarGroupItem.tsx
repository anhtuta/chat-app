import React, { memo } from "react";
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
  const mutedClasses = selected ? "text-on-selection" : "text-text-muted";

  return (
    <div className="sidebar-group-item-wrapper shrink-0" ref={(element) => registerRow(id, element)}>
      <button
        type="button"
        aria-current={selected ? "page" : undefined}
        onClick={() => onSelect(id)}
        className={`flex w-full cursor-pointer items-center gap-3 rounded-xl border-0 px-3 py-2.5 text-left font-sans -outline-offset-2 outline-link focus-visible:outline-2 ${selected ? "bg-selection-bg text-on-selection" : "bg-transparent text-text-primary hover:bg-surface-hover"}`}
      >
        <InitialsAvatar name={name} tint={id === "public" ? PUBLIC_CHAT_TINT : getAvatarTint(id)} />
        <span className="flex min-w-0 flex-1 flex-col gap-0.5">
          <span className="flex min-h-5 items-center justify-between gap-2">
            <span className="truncate text-sm font-semibold" title={name}>
              {name}
            </span>
            {latestMessageAt ? (
              <time
                className={`shrink-0 text-xs ${mutedClasses}`}
                dateTime={latestMessageAt}
                title={formatAbsoluteTimeVi(latestMessageAt)}
              >
                {formatChatListTime(latestMessageAt)}
              </time>
            ) : null}
          </span>
          <span className="flex min-h-5 items-center justify-between gap-2">
            <span className={`truncate text-[13px] ${mutedClasses}`}>{preview}</span>
            {/* sidebar-badge has no styles; the e2e tests look for it. */}
            {unreadCount > 0 ? (
              <span className="sidebar-badge min-w-5 shrink-0 rounded-[10px] bg-primary px-1.5 text-center text-xs/5 font-semibold text-on-primary">
                {unreadCount}
              </span>
            ) : null}
          </span>
        </span>
      </button>
    </div>
  );
}

export default memo(SidebarGroupItem);
