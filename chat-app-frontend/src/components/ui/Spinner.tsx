import React from "react";

interface SpinnerProps {
  label?: string;
  /** For an area that is loading: centered with space around it, in the theme's color. */
  isCentered?: boolean;
}

export function Spinner({ label = "Loading", isCentered = false }: SpinnerProps) {
  return (
    <div
      role="progressbar"
      aria-label={label}
      className={`size-6 animate-spin rounded-full border-3 border-current border-r-transparent ${isCentered ? "mx-auto my-6 text-primary" : ""}`}
    />
  );
}
