import React, { useState } from "react";
import { Button, IconButton, Popover } from "@mui/material";
import LogoutIcon from "@mui/icons-material/Logout";
import MoreHorizIcon from "@mui/icons-material/MoreHoriz";
import type { ThemeId, ThemeOption } from "../../types/theme";
import ThemeSwatches from "./ThemeSwatches";

interface AccountMenuProps {
  selectedThemeId: ThemeId;
  onThemeChange: (themeId: ThemeId) => void;
  themeOptions: ThemeOption[];
  onLogout: () => void | Promise<void>;
}

/** A popover, not a role="menu": the theme swatches are toggle buttons in a grid. */
function AccountMenu({ selectedThemeId, onThemeChange, themeOptions, onLogout }: AccountMenuProps) {
  const [anchorEl, setAnchorEl] = useState<HTMLElement | null>(null);
  const isOpen = Boolean(anchorEl);

  return (
    <div className="account-menu-wrapper">
      <IconButton
        onClick={(event) => setAnchorEl(event.currentTarget)}
        title="Account menu"
        aria-label="Account menu"
        aria-haspopup="dialog"
        aria-expanded={isOpen}
        size="small"
      >
        <MoreHorizIcon fontSize="small" />
      </IconButton>
      <Popover
        open={isOpen}
        anchorEl={anchorEl}
        onClose={() => setAnchorEl(null)}
        anchorOrigin={{ vertical: "top", horizontal: "right" }}
        transformOrigin={{ vertical: "bottom", horizontal: "right" }}
        slotProps={{ paper: { className: "account-menu-paper", role: "dialog", "aria-label": "Account menu" } }}
      >
        <ThemeSwatches options={themeOptions} selectedThemeId={selectedThemeId} onSelect={onThemeChange} />
        <Button color="error" fullWidth startIcon={<LogoutIcon />} onClick={onLogout} className="account-menu-logout">
          Log out
        </Button>
      </Popover>
    </div>
  );
}

export default AccountMenu;
