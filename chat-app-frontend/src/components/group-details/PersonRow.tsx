import React from "react";
import { getAvatarTint } from "../../theme/avatarTints";
import InitialsAvatar from "../InitialsAvatar";

interface PersonRowProps {
  username: string;
  displayName: string;
  /** Added after the name. */
  nameSuffix?: string;
  /** Tooltip of the username. */
  usernameTitle?: string;
  /** Small lines under the username. */
  details?: string[];
  /** Shown at the end of the row. */
  children: React.ReactNode;
}

/** A person in the Members or Banned list. */
function PersonRow({
  username,
  displayName,
  nameSuffix = "",
  usernameTitle,
  details = [],
  children,
}: PersonRowProps) {
  return (
    <div className="person-row-wrapper flex items-center gap-3 border-b border-border px-1 py-2.5">
      <InitialsAvatar name={displayName} tint={getAvatarTint(username)} shape="round" size={36} />
      <div className="flex min-w-0 flex-1 flex-col text-xs/normal wrap-anywhere text-text-muted">
        <span className="text-sm/[17px] font-semibold text-text-primary">
          {displayName}
          {nameSuffix}
        </span>
        <span title={usernameTitle}>@{username}</span>
        {details.map((detail) => (
          <span key={detail}>{detail}</span>
        ))}
      </div>
      {children}
    </div>
  );
}

export default PersonRow;
