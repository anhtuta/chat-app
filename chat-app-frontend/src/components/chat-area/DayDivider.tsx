import React from "react";
import { formatDayLabel } from "../../utils/dateUtils";

interface DayDividerProps {
  timestamp: string;
}

function DayDivider({ timestamp }: DayDividerProps) {
  return (
    <div className="day-divider-wrapper my-4 flex items-center gap-3 text-xs/normal font-semibold text-text-muted before:h-px before:flex-1 before:bg-border after:h-px after:flex-1 after:bg-border">
      {formatDayLabel(timestamp)}
    </div>
  );
}

export default DayDivider;
