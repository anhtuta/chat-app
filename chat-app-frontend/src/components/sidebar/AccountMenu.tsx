import React from "react";
import { EllipsisIcon, LogOutIcon } from "lucide-react";
import type { ThemeId, ThemeOption } from "../../types/theme";
import { Button } from "../ui/Button";
import { Popover } from "../ui/Popover";
import ThemeSwatches from "./ThemeSwatches";

interface AccountMenuProps {
  selectedThemeId: ThemeId;
  onThemeChange: (themeId: ThemeId) => void;
  themeOptions: ThemeOption[];
  onLogout: () => void | Promise<void>;
}

/** A popover, not a role="menu": the theme swatches are toggle buttons in a grid. */
function AccountMenu({ selectedThemeId, onThemeChange, themeOptions, onLogout }: AccountMenuProps) {
  return (
    <div className="account-menu-wrapper">
      <Popover label="Account menu" icon={<EllipsisIcon size={20} />}>
        <ThemeSwatches options={themeOptions} selectedThemeId={selectedThemeId} onSelect={onThemeChange} />
        <Button variant="text" tone="danger" fullWidth align="start" onClick={onLogout}>
          <LogOutIcon size={20} />
          Log out
        </Button>
      </Popover>
    </div>
  );
}

export default AccountMenu;
