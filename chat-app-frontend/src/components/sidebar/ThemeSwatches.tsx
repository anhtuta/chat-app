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
      <p id="theme-swatches-title">Theme</p>
      <div className="theme-swatches-grid">
        {options.map((option) => (
          <button
            key={option.id}
            type="button"
            aria-pressed={option.id === selectedThemeId}
            onClick={() => onSelect(option.id)}
          >
            <span
              className="theme-swatches-colors"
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
