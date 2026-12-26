export type ThemeId = "forest" | "ocean" | "arcticBlue" | "darkSlate" | "darkForest" | "darkPurple";

export interface ThemeOption {
  id: ThemeId;
  label: string;
  /** Preview colors for the theme picker. */
  accent: string;
  background: string;
}

/** A color role from the design canvas. Each maps onto one `--color-*` CSS variable. */
export type TokenName =
  | "bg"
  | "side"
  | "panel"
  | "bubble"
  | "line"
  | "line2"
  | "ink"
  | "ink2"
  | "muted"
  | "acc"
  | "accInk"
  | "soft"
  | "softInk"
  | "hover"
  | "field"
  | "link"
  | "danger"
  | "dangerInk"
  | "warnBg"
  | "warnInk"
  | "warnLine"
  | "ok"
  | "warnDot"
  | "disabled"
  | "avInk"
  | "ring"
  | "shadow"
  | "overlay";

export interface ThemePreset {
  id: ThemeId;
  label: string;
  mode: "light" | "dark";
  tokens: Record<TokenName, string>;
}

export type ThemeCssVars = Record<string, string>;
