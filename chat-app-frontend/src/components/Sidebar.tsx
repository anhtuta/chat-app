import React from "react";
import { Drawer, IconButton } from "@mui/material";
import AddIcon from "@mui/icons-material/Add";
import ChatBubbleOutlineIcon from "@mui/icons-material/ChatBubbleOutlineOutlined";
import LinkOutlinedIcon from "@mui/icons-material/LinkOutlined";
import type { ChatGroup } from "../types/groups";
import type { ThemeId, ThemeOption } from "../types/theme";
import type { ChatRouteId } from "./sidebar/SidebarGroupItem";
import SidebarGroupList from "./sidebar/SidebarGroupList";
import SidebarUserDetails from "./SidebarUserDetails";
import "./Sidebar.css";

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
    <div className="sidebar-wrapper">
      <Drawer variant="permanent">
        <div className="sidebar-header">
          <ChatBubbleOutlineIcon className="sidebar-logo" aria-hidden="true" />
          <h2>
            Chats
            {totalUnreadCount > 0 ? <span className="sidebar-total-unread"> ({totalUnreadCount})</span> : null}
          </h2>
          <IconButton
            onClick={onJoinGroupClick}
            title="Join group with link"
            aria-label="Join group with link"
            className="sidebar-header-button"
          >
            <LinkOutlinedIcon fontSize="small" />
          </IconButton>
          <IconButton
            onClick={onCreateGroupClick}
            title="Create group"
            aria-label="Create group"
            className="sidebar-header-button primary"
          >
            <AddIcon fontSize="small" />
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
      </Drawer>
    </div>
  );
}

export default Sidebar;
