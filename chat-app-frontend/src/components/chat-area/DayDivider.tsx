import React from "react";
import { formatDayLabel } from "../../utils/dateUtils";

interface DayDividerProps {
  timestamp: string;
}

function DayDivider({ timestamp }: DayDividerProps) {
  return <div className="day-divider-wrapper">{formatDayLabel(timestamp)}</div>;
}

export default DayDivider;
