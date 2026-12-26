import React from "react";
import { InputAdornment, OutlinedInput } from "@mui/material";
import SearchIcon from "@mui/icons-material/Search";

interface SidebarSearchProps {
  value: string;
  onChange: (value: string) => void;
}

function SidebarSearch({ value, onChange }: SidebarSearchProps) {
  return (
    <div className="sidebar-search-wrapper">
      <OutlinedInput
        value={value}
        onChange={(event) => onChange(event.target.value)}
        placeholder="Search chats"
        inputProps={{ "aria-label": "Search chats" }}
        size="small"
        fullWidth
        startAdornment={
          <InputAdornment position="start">
            <SearchIcon fontSize="small" />
          </InputAdornment>
        }
      />
    </div>
  );
}

export default SidebarSearch;
