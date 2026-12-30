import React from "react";
import { HelpText } from "../ui/HelpText";

interface EmptyNoteProps {
  title?: string;
  children?: React.ReactNode;
}

/** Says that a list has nothing to show. */
function EmptyNote({ title, children }: EmptyNoteProps) {
  return (
    <div className="empty-note-wrapper px-1 py-4">
      <HelpText>
        {title ? <strong className="block text-sm/normal font-semibold text-text-primary">{title}</strong> : null}
        {children}
      </HelpText>
    </div>
  );
}

export default EmptyNote;
