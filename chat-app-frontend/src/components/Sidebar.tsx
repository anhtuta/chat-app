import React from "react";
import { Link2Icon, MessageSquareIcon, PlusIcon } from "lucide-react";
import type { ChatGroup } from "../types/groups";
import type { ThemeId, ThemeOption } from "../types/theme";
import type { ChatRouteId } from "./sidebar/SidebarGroupItem";
import SidebarGroupList from "./sidebar/SidebarGroupList";
import SidebarUserDetails from "./SidebarUserDetails";
import { IconButton } from "./ui/IconButton";

interface SidebarProps {
  groups: ChatGroup[];
  totalUnreadCount: number;
  currentChatId: ChatRouteId;
  onChatSelect: (chatId: ChatRouteId) => void;
  onCreateGroupClick: () => void;
  onJoinGroupClick: () => void;
  selectedThemeId: ThemeId;
  onThemeChange: (themeId: ThemeId) => void;
  themeOptions: ThemeOption[];
  username?: string | null;
  fullname?: string | null;
  onLogout: () => void | Promise<void>;
}

function Sidebar({
  groups,
  totalUnreadCount,
  currentChatId,
  onChatSelect,
  onCreateGroupClick,
  onJoinGroupClick,
  selectedThemeId,
  onThemeChange,
  themeOptions,
  username,
  fullname,
  onLogout,
}: SidebarProps) {
  return (
    <div className="sidebar-wrapper flex w-75 shrink-0 flex-col overflow-hidden border-r border-border bg-surface-sidebar">
      <div className="flex shrink-0 items-center gap-2 px-4 pt-4.5 pb-3">
        <MessageSquareIcon className="text-primary" />
        <h2 className="flex-1 text-lg font-bold">
          Chats
          {totalUnreadCount > 0 ? (
            <span className="text-sm font-semibold text-text-muted"> ({totalUnreadCount})</span>
          ) : null}
        </h2>
        <IconButton label="Join group with link" shape="square" onClick={onJoinGroupClick}>
          <Link2Icon size={20} />
        </IconButton>
        <IconButton label="Create group" tone="primary" shape="square" onClick={onCreateGroupClick}>
          <PlusIcon size={20} />
        </IconButton>
      </div>
      <SidebarGroupList
        groups={groups}
        currentChatId={currentChatId}
        username={username}
        onChatSelect={onChatSelect}
        onJoinGroupClick={onJoinGroupClick}
      />
      <SidebarUserDetails
        username={username}
        fullname={fullname}
        selectedThemeId={selectedThemeId}
        onThemeChange={onThemeChange}
        themeOptions={themeOptions}
        onLogout={onLogout}
      />
    </div>
  );
}

export default Sidebar;
