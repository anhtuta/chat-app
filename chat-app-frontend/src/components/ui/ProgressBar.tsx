import React from "react";
import { Progress } from "@base-ui/react/progress";

interface ProgressBarProps {
  label: string;
  /** From 0 to 100. */
  value: number;
}

/** Uses the text color around it, so it also shows on colored backgrounds. */
export function ProgressBar({ label, value }: ProgressBarProps) {
  return (
    <Progress.Root value={value} aria-label={label}>
      <Progress.Track className="h-1 overflow-hidden rounded-full bg-current/30">
        <Progress.Indicator className="bg-current transition-[width] duration-400" />
      </Progress.Track>
    </Progress.Root>
  );
}
