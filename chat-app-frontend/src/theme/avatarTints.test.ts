import { AVATAR_TINTS, getAvatarTint } from "./avatarTints";

describe("getAvatarTint", () => {
  it("gives the same key the same tint", () => {
    expect(getAvatarTint("alice")).toBe(getAvatarTint("alice"));
  });

  it("spreads neighbouring group ids over all tints", () => {
    const tints = new Set([1, 2, 3, 4, 5].map((id) => getAvatarTint(id)));
    expect(tints.size).toBe(AVATAR_TINTS.length);
  });
});
