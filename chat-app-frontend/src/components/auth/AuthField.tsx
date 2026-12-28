import React, { useState } from "react";
import { Button } from "../ui/Button";
import { TextField, type TextFieldHint } from "../ui/TextField";

interface AuthFieldProps {
  label: string;
  value: string;
  onChange: (value: string) => void;
  autoComplete: string;
  /** Adds a show/hide toggle and masks the value. */
  isPassword?: boolean;
  hint?: TextFieldHint | null;
}

function AuthField({ isPassword = false, ...fieldProps }: AuthFieldProps) {
  const [isShown, setIsShown] = useState(false);
  const toggleLabel = `${isShown ? "Hide" : "Show"} ${fieldProps.label.toLowerCase()}`;

  return (
    <div className="auth-field-wrapper">
      <TextField
        {...fieldProps}
        type={isPassword && !isShown ? "password" : "text"}
        required
        endAdornment={
          isPassword ? (
            <Button
              variant="text"
              size="small"
              onClick={() => setIsShown((shown) => !shown)}
              title={toggleLabel}
              aria-label={toggleLabel}
            >
              {isShown ? "Hide" : "Show"}
            </Button>
          ) : null
        }
      />
    </div>
  );
}

export default AuthField;
