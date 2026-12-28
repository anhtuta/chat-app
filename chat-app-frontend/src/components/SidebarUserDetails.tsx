import React from "react";
import type { ThemeId, ThemeOption } from "../types/theme";
import InitialsAvatar from "./InitialsAvatar";
import AccountMenu from "./sidebar/AccountMenu";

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
    <div className="sidebar-user-details-wrapper flex shrink-0 items-center gap-2.5 border-t border-border px-4 py-3">
      <InitialsAvatar name={displayName} shape="round" size={36} />
      <div className="flex min-w-0 flex-1 flex-col">
        <span className="truncate text-sm/normal font-semibold" title={displayName}>
          {displayName}
        </span>
        <span className="truncate text-xs/normal text-text-muted" title={`@${displayUsername}`}>
          @{displayUsername}
        </span>
      </div>
      <AccountMenu {...accountMenuProps} />
    </div>
  );
}

export default SidebarUserDetails;
