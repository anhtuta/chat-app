import React from "react";
import { SearchIcon } from "lucide-react";
import { TextField } from "../ui/TextField";

interface SidebarSearchProps {
  value: string;
  onChange: (value: string) => void;
}

function SidebarSearch({ value, onChange }: SidebarSearchProps) {
  return (
    <div className="sidebar-search-wrapper shrink-0 px-4 pb-3">
      <TextField
        label="Search chats"
        isLabelHidden
        value={value}
        onChange={onChange}
        placeholder="Search chats"
        size="small"
        startAdornment={<SearchIcon size={20} />}
      />
    </div>
  );
}

export default SidebarSearch;
