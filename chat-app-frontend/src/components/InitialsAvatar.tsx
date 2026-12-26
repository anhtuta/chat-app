import React from "react";
import { getInitials } from "../utils/initials";
import { type AvatarTint } from "../theme/avatarTints";
import "./InitialsAvatar.css";

interface InitialsAvatarProps {
  name: string;
  /** Without a tint the avatar uses the theme's selection colors (the current user). */
  tint?: AvatarTint;
  shape?: "square" | "round";
  size?: number;
}

/** Decorative: the name is always shown next to it. */
function InitialsAvatar({ name, tint, shape = "square", size = 40 }: InitialsAvatarProps) {
  return (
    <div
      className={`initials-avatar-wrapper ${shape}`}
      style={{ width: size, height: size, background: tint?.background, color: tint?.ink }}
      aria-hidden="true"
    >
      {getInitials(name)}
    </div>
  );
}

export default InitialsAvatar;
