import React from "react";

interface CardProps {
  children: React.ReactNode;
}

/** A raised panel that stacks its content. */
export function Card({ children }: CardProps) {
  return (
    <div className="flex flex-col gap-5 rounded-2xl border border-border bg-surface-raised p-8 shadow-[0_12px_32px_var(--color-shadow)]">
      {children}
    </div>
  );
}
