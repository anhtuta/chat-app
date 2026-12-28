import React from "react";
import { getInitials } from "../utils/initials";
import { type AvatarTint } from "../theme/avatarTints";

interface InitialsAvatarProps {
  name: string;
  /** Without a tint the avatar uses the theme's selection colors (the current user). */
  tint?: AvatarTint;
  shape?: "square" | "round";
  size?: number;
}

/** Decorative: the name is always shown next to it. */
function InitialsAvatar({ name, tint, shape = "square", size = 40 }: InitialsAvatarProps) {
  const isRound = shape === "round";
  let textClasses = isRound ? "text-xs font-semibold" : "text-[13px] font-bold";
  if (size > 50) {
    textClasses = "text-[22px] font-bold";
  }

  return (
    <div
      className={`initials-avatar-wrapper flex shrink-0 items-center justify-center bg-selection-bg text-on-selection ${isRound ? "rounded-full" : "rounded-xl"} ${textClasses}`}
      style={{ width: size, height: size, background: tint?.background, color: tint?.ink }}
      aria-hidden="true"
    >
      {getInitials(name)}
    </div>
  );
}

export default InitialsAvatar;
