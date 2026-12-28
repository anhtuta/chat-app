import React from "react";
import type { ThemeId, ThemeOption } from "../../types/theme";

interface ThemeSwatchesProps {
  options: ThemeOption[];
  selectedThemeId: ThemeId;
  onSelect: (themeId: ThemeId) => void;
}

function ThemeSwatches({ options, selectedThemeId, onSelect }: ThemeSwatchesProps) {
  return (
    <div className="theme-swatches-wrapper" role="group" aria-labelledby="theme-swatches-title">
      <p id="theme-swatches-title" className="mb-2 text-xs/normal font-semibold text-text-muted">Theme</p>
      <div className="mb-3 grid grid-cols-3 gap-1.5">
        {options.map((option) => (
          <button
            key={option.id}
            type="button"
            aria-pressed={option.id === selectedThemeId}
            onClick={() => onSelect(option.id)}
            className="flex cursor-pointer flex-col items-center gap-1 rounded-control border-2 border-border bg-transparent p-1.5 font-sans text-[11px] font-medium text-text-primary outline-offset-2 outline-link hover:bg-surface-hover focus-visible:outline-2 aria-pressed:border-primary"
          >
            <span
              className="h-4.5 w-full rounded-[5px] border border-border"
              style={{ background: `linear-gradient(90deg, ${option.accent} 50%, ${option.background} 50%)` }}
            />
            {option.label}
          </button>
        ))}
      </div>
    </div>
  );
}

export default ThemeSwatches;
