import fs from "node:fs";
import path from "node:path";
import { DEFAULT_THEME_ID, THEME_PRESETS, TOKEN_CSS_VARS, buildTheme, getThemePreset } from "./tokens";
import type { TokenName } from "../types/theme";

function luminance(hex: string): number {
  const value = Number.parseInt(hex.replace("#", ""), 16);
  const channels = [(value >> 16) & 255, (value >> 8) & 255, value & 255].map((channel) => {
    const c = channel / 255;
    return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
  });
  return 0.2126 * channels[0] + 0.7152 * channels[1] + 0.0722 * channels[2];
}

function contrast(a: string, b: string): number {
  const [hi, lo] = [luminance(a), luminance(b)].sort((x, y) => y - x);
  return (hi + 0.05) / (lo + 0.05);
}

// Text token on background token: every pair must reach WCAG AA for body text.
const TEXT_PAIRS: [TokenName, TokenName][] = [
  ["ink", "bg"],
  ["ink", "panel"],
  ["ink", "bubble"],
  ["ink2", "panel"],
  ["muted", "panel"],
  ["muted", "bg"],
  ["accInk", "acc"],
  ["softInk", "soft"],
  ["warnInk", "warnBg"],
  ["dangerInk", "danger"],
  ["link", "panel"],
  ["link", "field"],
];

describe("theme presets", () => {
  describe.each(THEME_PRESETS.map((preset) => [preset.id, preset] as const))("%s", (_id, preset) => {
    it.each(TEXT_PAIRS)("%s on %s meets 4.5:1", (text, background) => {
      expect(contrast(preset.tokens[text], preset.tokens[background])).toBeGreaterThanOrEqual(4.5);
    });
  });

  it("keeps the stored theme ids", () => {
    expect(THEME_PRESETS.map((preset) => preset.id)).toEqual([
      "forest",
      "ocean",
      "arcticBlue",
      "darkSlate",
      "darkForest",
      "darkPurple",
    ]);
  });

  it("falls back to the default preset for an unknown id", () => {
    expect(getThemePreset("darkNeon").id).toBe(DEFAULT_THEME_ID);
  });

  it("builds a dark MUI palette for dark presets", () => {
    expect(buildTheme(getThemePreset("darkPurple")).muiTheme.palette.mode).toBe("dark");
    expect(buildTheme(getThemePreset("forest")).muiTheme.palette.mode).toBe("light");
  });

  it("paints the Forest preset in index.css before React loads", () => {
    const css = fs.readFileSync(path.resolve(__dirname, "../index.css"), "utf8");
    const { cssVars } = buildTheme(getThemePreset("forest"));
    for (const name of Object.values(TOKEN_CSS_VARS)) {
      const match = css.match(new RegExp(`${name}:\\s*([^;]+);`));
      expect(match?.[1].replace(/\s/g, "").toLowerCase(), name).toBe(cssVars[name].replace(/\s/g, "").toLowerCase());
    }
  });
});
