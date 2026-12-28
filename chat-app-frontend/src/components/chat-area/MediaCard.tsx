import React from "react";

interface MediaCardProps {
  children: React.ReactNode;
}

/** The box around an attachment. On a sent message it is a lighter shade of the bubble. */
function MediaCard({ children }: MediaCardProps) {
  return (
    <div className="media-card-wrapper flex flex-col gap-2 rounded-control bg-[rgb(255_255_255/0.08)] p-2.5 group-data-[side=other]/bubble:bg-surface">
      {children}
    </div>
  );
}

export default MediaCard;
