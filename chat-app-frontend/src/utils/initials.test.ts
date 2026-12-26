import { getInitials } from "./initials";

describe("getInitials", () => {
  it.each([
    ["Backend Guild", "BG"],
    ["Alex van Nguyen", "AV"],
    ["u1", "U"],
    ["  Group   12 ", "G1"],
    ["", ""],
  ])("turns %j into %j", (name, initials) => {
    expect(getInitials(name)).toBe(initials);
  });
});
