import React from "react";

const TONE_CLASSES = {
  error: "border-error/40 bg-error/10 text-text-primary",
  warning: "border-warning-border bg-warning-bg text-warning-text",
  info: "border-border bg-selection-bg text-on-selection",
};

interface AlertProps {
  tone: keyof typeof TONE_CLASSES;
  children: React.ReactNode;
}

export function Alert({ tone, children }: AlertProps) {
  return (
    <div role="alert" className={`rounded-control border px-4 py-3 text-sm ${TONE_CLASSES[tone]}`}>
      {children}
    </div>
  );
}
