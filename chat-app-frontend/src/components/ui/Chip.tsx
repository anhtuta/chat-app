import React from "react";
import { XIcon } from "lucide-react";

interface ChipProps {
  label: string;
  onRemove: () => void;
}

export function Chip({ label, onRemove }: ChipProps) {
  const removeLabel = `Remove ${label}`;
  return (
    <span className="flex h-8 max-w-full items-center gap-1.5 rounded-full bg-selection-bg pr-2 pl-3 text-[13px] font-medium text-on-selection">
      <span className="truncate">{label}</span>
      <button
        type="button"
        onClick={onRemove}
        title={removeLabel}
        aria-label={removeLabel}
        className="flex shrink-0 cursor-pointer items-center justify-center rounded-full border-0 bg-transparent p-0.5 text-inherit outline-link hover:bg-current/15 focus-visible:outline-2"
      >
        <XIcon size={14} />
      </button>
    </span>
  );
}
