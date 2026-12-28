import React from "react";

export function Spinner() {
  return (
    <div
      role="progressbar"
      aria-label="Loading"
      className="size-6 animate-spin rounded-full border-3 border-current border-r-transparent"
    />
  );
}
