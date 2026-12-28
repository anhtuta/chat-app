import React from "react";
import { Field } from "@base-ui/react/field";

export interface TextFieldHint {
  tone: "neutral" | "success" | "error";
  text: string;
}

const HINT_CLASSES: Record<TextFieldHint["tone"], string> = {
  neutral: "text-text-muted",
  success: "text-link",
  error: "text-error",
};

interface TextFieldProps {
  label: string;
  value: string;
  onChange: (value: string) => void;
  type?: "text" | "password";
  autoComplete?: string;
  required?: boolean;
  /** Shown under the input. The error tone also marks the field as invalid. */
  hint?: TextFieldHint | null;
  /** Shown inside the input's box, after the text. */
  endAdornment?: React.ReactNode;
}

/** Base UI's Field links the label and the hint to the input. */
export function TextField({ label, value, onChange, hint, endAdornment, ...inputProps }: TextFieldProps) {
  const isInvalid = hint?.tone === "error";
  const boxClasses = isInvalid
    ? "border-error"
    : "border-border hover:border-border-strong focus-within:border-primary focus-within:ring-3 focus-within:ring-focus-ring";

  return (
    <Field.Root invalid={isInvalid}>
      <Field.Label className="mb-1.5 block text-sm/[17px] font-semibold">{label}</Field.Label>
      <div className={`flex min-h-11 items-center rounded-control border bg-surface-soft ${boxClasses}`}>
        <Field.Control
          {...inputProps}
          value={value}
          onValueChange={onChange}
          className="min-w-0 flex-1 self-stretch rounded-[inherit] border-0 bg-transparent px-3.5 font-sans text-base text-text-primary outline-none"
        />
        {endAdornment ? <div className="pr-3.5">{endAdornment}</div> : null}
      </div>
      {hint ? (
        <Field.Description
          className={`mt-1.5 text-[13px] ${HINT_CLASSES[hint.tone]}`}
          role={isInvalid ? "alert" : undefined}
        >
          {hint.text}
        </Field.Description>
      ) : null}
    </Field.Root>
  );
}
