import React from "react";
import type { ThemeId, ThemeOption } from "../types/theme";
import InitialsAvatar from "./InitialsAvatar";
import AccountMenu from "./sidebar/AccountMenu";
import "./SidebarUserDetails.css";

interface SidebarUserDetailsProps {
  username?: string | null;
  fullname?: string | null;
  selectedThemeId: ThemeId;
  onThemeChange: (themeId: ThemeId) => void;
  themeOptions: ThemeOption[];
  onLogout: () => void | Promise<void>;
}

function SidebarUserDetails({ username, fullname, ...accountMenuProps }: SidebarUserDetailsProps) {
  const displayUsername = username?.trim() || "unknown";
  const displayName = fullname?.trim() || displayUsername;

  return (
    <div className="sidebar-user-details-wrapper">
      <InitialsAvatar name={displayName} shape="round" size={36} />
      <div className="sidebar-user-details-text">
        <span className="sidebar-user-details-fullname" title={displayName}>
          {displayName}
        </span>
        <span className="sidebar-user-details-username" title={`@${displayUsername}`}>
          @{displayUsername}
        </span>
      </div>
      <AccountMenu {...accountMenuProps} />
    </div>
  );
}

export default SidebarUserDetails;
