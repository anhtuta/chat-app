import React from "react";

interface SpinnerProps {
  label?: string;
}

export function Spinner({ label = "Loading" }: SpinnerProps) {
  return (
    <div
      role="progressbar"
      aria-label={label}
      className="size-6 animate-spin rounded-full border-3 border-current border-r-transparent"
    />
  );
}
