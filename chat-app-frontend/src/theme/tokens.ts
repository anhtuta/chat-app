import { createTheme, type Theme } from "@mui/material";
import type { ThemeCssVars, ThemeId, ThemeOption, ThemePreset, TokenName } from "../types/theme";

export const THEME_STORAGE_KEY = "chat-app-theme";
export const DEFAULT_THEME_ID: ThemeId = "forest";

/** Each token's CSS variable. Component CSS reads only these names. */
export const TOKEN_CSS_VARS: Record<TokenName, string> = {
    bg: "--color-surface",
    side: "--color-surface-sidebar",
    panel: "--color-surface-raised",
    bubble: "--color-message-received",
    line: "--color-border",
    line2: "--color-border-strong",
    ink: "--color-text-primary",
    ink2: "--color-text-secondary",
    muted: "--color-text-muted",
    acc: "--color-primary",
    accInk: "--color-on-primary",
    soft: "--color-selection-bg",
    softInk: "--color-on-selection",
    hover: "--color-surface-hover",
    field: "--color-surface-soft",
    link: "--color-link",
    danger: "--color-error",
    dangerInk: "--color-on-error",
    warnBg: "--color-warning-bg",
    warnInk: "--color-warning-text",
    warnLine: "--color-warning-border",
    ok: "--color-status-success-text",
    warnDot: "--color-status-warning",
    disabled: "--color-disabled",
    avInk: "--color-avatar-ink",
    ring: "--color-focus-ring",
    shadow: "--color-shadow",
    overlay: "--color-overlay",
};

type StatusTokenName = "danger" | "dangerInk" | "warnBg" | "warnInk" | "warnLine" | "ok" | "warnDot";
type ModeTokens = Record<Exclude<TokenName, StatusTokenName>, string>;

// Values are the hand-tuned ones from the design canvas (record 55), not derived.
const lightStatus: Record<StatusTokenName, string> = {
    danger: "#B3261E",
    dangerInk: "#FFFFFF",
    warnBg: "#FFF3DF",
    warnInk: "#6A4300",
    warnLine: "#F1DDB6",
    ok: "#2E7D32",
    warnDot: "#C77700",
};

const darkStatus: Record<StatusTokenName, string> = {
    danger: "#FF8A80",
    dangerInk: "#2A0B08",
    warnBg: "#3A2A0E",
    warnInk: "#FFD58A",
    warnLine: "#5A4318",
    ok: "#4ADE80",
    warnDot: "#FFB547",
};

function light(id: ThemeId, label: string, tokens: ModeTokens): ThemePreset {
    return { id, label, mode: "light", tokens: { ...lightStatus, ...tokens } };
}

function dark(id: ThemeId, label: string, tokens: ModeTokens): ThemePreset {
    return { id, label, mode: "dark", tokens: { ...darkStatus, ...tokens } };
}

export const THEME_PRESETS: ThemePreset[] = [
    light("forest", "Forest", {
        bg: "#F7F8F3",
        side: "#FBFCF8",
        panel: "#FFFFFF",
        bubble: "#FFFFFF",
        line: "#E1E6DA",
        line2: "#CFD8C6",
        ink: "#1E2A1B",
        ink2: "#3A4636",
        muted: "#586553",
        acc: "#3E7A47",
        accInk: "#FFFFFF",
        soft: "#DCEBD5",
        softInk: "#1F3A24",
        hover: "#EEF2E8",
        field: "#F2F4EE",
        link: "#2F6A39",
        disabled: "#B9C4B2",
        avInk: "#EEF3E8",
        ring: "rgba(62, 122, 71, 0.15)",
        shadow: "rgba(31, 58, 36, 0.12)",
        overlay: "rgba(20, 32, 18, 0.45)",
    }),
    light("ocean", "Ocean", {
        bg: "#F4F9F7",
        side: "#FAFDFB",
        panel: "#FFFFFF",
        bubble: "#FFFFFF",
        line: "#DCE8E4",
        line2: "#C3D6D0",
        ink: "#16363C",
        ink2: "#2E4C52",
        muted: "#4D6569",
        acc: "#1F7A70",
        accInk: "#FFFFFF",
        soft: "#D3ECE7",
        softInk: "#123A35",
        hover: "#EAF3F0",
        field: "#EEF5F2",
        link: "#1A6A61",
        disabled: "#AFC4BF",
        avInk: "#E9F4F1",
        ring: "rgba(31, 122, 112, 0.18)",
        shadow: "rgba(22, 54, 60, 0.12)",
        overlay: "rgba(15, 35, 40, 0.45)",
    }),
    light("arcticBlue", "Arctic Blue", {
        bg: "#F3F7FB",
        side: "#F9FBFD",
        panel: "#FFFFFF",
        bubble: "#FFFFFF",
        line: "#DCE4EE",
        line2: "#C3CFDE",
        ink: "#0B2447",
        ink2: "#263E5E",
        muted: "#4E5D74",
        acc: "#4458A6",
        accInk: "#FFFFFF",
        soft: "#DCE5F6",
        softInk: "#0B2447",
        hover: "#EBF0F7",
        field: "#EEF2F8",
        link: "#36498F",
        disabled: "#B4C0D3",
        avInk: "#E8EEF8",
        ring: "rgba(68, 88, 166, 0.18)",
        shadow: "rgba(11, 36, 71, 0.12)",
        overlay: "rgba(8, 22, 44, 0.45)",
    }),
    dark("darkSlate", "Dark Slate", {
        bg: "#0F1419",
        side: "#121A22",
        panel: "#16202A",
        bubble: "#1B2733",
        line: "#243242",
        line2: "#33465A",
        ink: "#E8EEF4",
        ink2: "#C3CED9",
        muted: "#9AA8B6",
        acc: "#00D9FF",
        accInk: "#03222B",
        soft: "#12323D",
        softInk: "#BFF4FF",
        hover: "#1B2733",
        field: "#1B2733",
        link: "#5EE6FF",
        disabled: "#33465A",
        avInk: "#BFF4FF",
        ring: "rgba(0, 217, 255, 0.22)",
        shadow: "rgba(0, 0, 0, 0.45)",
        overlay: "rgba(0, 0, 0, 0.6)",
    }),
    dark("darkForest", "Dark Forest", {
        bg: "#081B15",
        side: "#0B231B",
        panel: "#0E2A20",
        bubble: "#133428",
        line: "#1E4034",
        line2: "#2B5546",
        ink: "#E6F2EC",
        ink2: "#C2D9CD",
        muted: "#9DBBAE",
        acc: "#52B788",
        accInk: "#03180F",
        soft: "#174634",
        softInk: "#C8F0DB",
        hover: "#133428",
        field: "#133428",
        link: "#7FD3A8",
        disabled: "#2B5546",
        avInk: "#C8F0DB",
        ring: "rgba(82, 183, 136, 0.25)",
        shadow: "rgba(0, 0, 0, 0.45)",
        overlay: "rgba(0, 0, 0, 0.6)",
    }),
    dark("darkPurple", "Dark Purple", {
        bg: "#121214",
        side: "#161619",
        panel: "#1A1A1E",
        bubble: "#222228",
        line: "#2A2A31",
        line2: "#3A3A44",
        ink: "#ECECF1",
        ink2: "#CACAD3",
        muted: "#A3A3AE",
        acc: "#5764EF",
        accInk: "#FFFFFF",
        soft: "#262A55",
        softInk: "#D5D9FF",
        hover: "#222228",
        field: "#222228",
        link: "#9AA2FF",
        disabled: "#3A3A44",
        avInk: "#D5D9FF",
        ring: "rgba(87, 100, 239, 0.3)",
        shadow: "rgba(0, 0, 0, 0.5)",
        overlay: "rgba(0, 0, 0, 0.6)",
    }),
];

export const themeOptions: ThemeOption[] = THEME_PRESETS.map(({ id, label, tokens }) => ({
    id,
    label,
    accent: tokens.acc,
    background: tokens.bg,
}));

/** The preset for a stored id, or the default preset when the id is unknown (e.g. a removed theme). */
export function getThemePreset(themeId: string): ThemePreset {
    return (
        THEME_PRESETS.find((preset) => preset.id === themeId) ??
        THEME_PRESETS.find((preset) => preset.id === DEFAULT_THEME_ID)!
    );
}

export interface BuiltTheme {
    cssVars: ThemeCssVars;
    muiTheme: Theme;
}

/** Builds both the `--color-*` CSS variables and the MUI theme from one preset. */
export function buildTheme(preset: ThemePreset): BuiltTheme {
    const t = preset.tokens;

    const cssVars = Object.fromEntries(
        (Object.keys(TOKEN_CSS_VARS) as TokenName[]).map((name) => [TOKEN_CSS_VARS[name], t[name]]),
    );

    const muiTheme = createTheme({
        palette: {
            mode: preset.mode,
            primary: { main: t.acc, contrastText: t.accInk },
            error: { main: t.danger, contrastText: t.dangerInk },
            success: { main: t.ok },
            background: { default: t.bg, paper: t.panel },
            text: { primary: t.ink, secondary: t.ink2, disabled: t.muted },
            divider: t.line,
            action: { hover: t.hover, selected: t.soft },
        },
        shape: { borderRadius: 10 },
        typography: {
            fontFamily: '"Inter", "Helvetica", "Arial", sans-serif',
        },
        components: {
            MuiButton: {
                styleOverrides: {
                    root: {
                        textTransform: "none",
                        // The accent is a fill color; as text it is too dark on Dark Purple panels.
                        variants: [
                            { props: { variant: "text", color: "primary" }, style: { color: t.link } },
                            { props: { variant: "outlined", color: "primary" }, style: { color: t.link } },
                        ],
                    },
                },
            },
            MuiFormLabel: {
                styleOverrides: {
                    root: { "&.Mui-focused:not(.Mui-error)": { color: t.link } },
                },
            },
            // MUI lightens Paper with a gradient in dark mode; the design uses flat panels.
            MuiPaper: {
                styleOverrides: { root: { backgroundImage: "none" } },
            },
            MuiOutlinedInput: {
                styleOverrides: {
                    root: {
                        backgroundColor: t.field,
                        "& .MuiOutlinedInput-notchedOutline": { borderColor: t.line },
                        "&:hover .MuiOutlinedInput-notchedOutline": { borderColor: t.line2 },
                        "&.Mui-focused .MuiOutlinedInput-notchedOutline": { borderColor: t.acc },
                    },
                    input: {
                        "&::placeholder": { color: t.muted, opacity: 1 },
                    },
                },
            },
            MuiDialog: {
                styleOverrides: {
                    paper: { backgroundColor: t.panel, boxShadow: `0 24px 60px ${t.shadow}` },
                },
            },
            MuiMenu: {
                styleOverrides: {
                    paper: {
                        backgroundColor: t.panel,
                        border: `1px solid ${t.line}`,
                        boxShadow: `0 16px 40px ${t.shadow}`,
                    },
                },
            },
            MuiDrawer: {
                styleOverrides: {
                    paper: { backgroundColor: t.panel, borderColor: t.line },
                },
            },
            MuiBackdrop: {
                styleOverrides: {
                    root: { "&:not(.MuiBackdrop-invisible)": { backgroundColor: t.overlay } },
                },
            },
        },
    });

    return { cssVars, muiTheme };
}
