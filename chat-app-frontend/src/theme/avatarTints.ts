export interface AvatarTint {
  background: string;
  ink: string;
}

// From the design canvas (record 55). Dark themes keep the same light tints, as on the canvas.
export const AVATAR_TINTS: AvatarTint[] = [
  { background: "#DCEBD5", ink: "#1F3A24" },
  { background: "#F3D9C4", ink: "#6B3A16" },
  { background: "#E8D7F1", ink: "#4F2A66" },
  { background: "#D3E0F5", ink: "#1C3F73" },
  { background: "#F5E3B8", ink: "#5E4300" },
];

export const PUBLIC_CHAT_TINT: AvatarTint = { background: "#E6E9E1", ink: "#3A4636" };

/** The same key (a group id or a username) always gets the same tint. */
export function getAvatarTint(key: string | number): AvatarTint {
  const hash = Array.from(String(key)).reduce((sum, char) => (sum * 31 + char.charCodeAt(0)) >>> 0, 0);
  return AVATAR_TINTS[hash % AVATAR_TINTS.length];
}
