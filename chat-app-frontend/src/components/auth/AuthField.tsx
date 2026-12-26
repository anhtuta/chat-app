import React, { useId, useState } from "react";
import { Button, InputAdornment, OutlinedInput } from "@mui/material";
import "./AuthField.css";

export interface AuthFieldHint {
  tone: "neutral" | "success" | "error";
  text: string;
}

interface AuthFieldProps {
  label: string;
  value: string;
  onChange: (value: string) => void;
  autoComplete: string;
  /** Adds a show/hide toggle and masks the value. */
  isPassword?: boolean;
  hint?: AuthFieldHint | null;
}

function AuthField({ label, value, onChange, autoComplete, isPassword = false, hint }: AuthFieldProps) {
  const id = useId();
  const [isShown, setIsShown] = useState(false);
  const toggleLabel = `${isShown ? "Hide" : "Show"} ${label.toLowerCase()}`;

  return (
    <div className="auth-field-wrapper">
      <label htmlFor={id}>{label}</label>
      <OutlinedInput
        id={id}
        type={isPassword && !isShown ? "password" : "text"}
        value={value}
        onChange={(event) => onChange(event.target.value)}
        autoComplete={autoComplete}
        aria-describedby={hint ? `${id}-hint` : undefined}
        error={hint?.tone === "error"}
        required
        fullWidth
        size="small"
        endAdornment={
          isPassword ? (
            <InputAdornment position="end">
              <Button
                size="small"
                onClick={() => setIsShown((shown) => !shown)}
                title={toggleLabel}
                aria-label={toggleLabel}
              >
                {isShown ? "Hide" : "Show"}
              </Button>
            </InputAdornment>
          ) : null
        }
      />
      {hint ? (
        <p
          id={`${id}-hint`}
          className={`auth-field-hint ${hint.tone}`}
          role={hint.tone === "error" ? "alert" : undefined}
        >
          {hint.text}
        </p>
      ) : null}
    </div>
  );
}

export default AuthField;
