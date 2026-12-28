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

type InputProps = Pick<
  React.ComponentProps<"input">,
  "autoComplete" | "autoFocus" | "disabled" | "inputMode" | "maxLength" | "min" | "onKeyDown" | "placeholder" | "required" | "step"
>;

interface TextFieldProps extends InputProps {
  label: string;
  /** Keeps the label for screen readers only. */
  isLabelHidden?: boolean;
  /** Adds "(optional)" to the label. */
  isOptional?: boolean;
  value: string;
  onChange: (value: string) => void;
  type?: "text" | "password" | "number";
  /** Makes it a text area that grows with its content between these numbers of lines. */
  rows?: { min: number; max: number };
  /** Shown under the input. The error tone also marks the field as invalid. */
  hint?: TextFieldHint | null;
  size?: "small" | "medium";
  /** Shown inside the input's box, before the text. */
  startAdornment?: React.ReactNode;
  /** Shown inside the input's box, after the text. */
  endAdornment?: React.ReactNode;
}

/** Base UI's Field links the label and the hint to the input. */
export function TextField({
  label,
  isLabelHidden = false,
  isOptional = false,
  value,
  onChange,
  rows,
  hint,
  size = "medium",
  startAdornment,
  endAdornment,
  disabled,
  ...inputProps
}: TextFieldProps) {
  const isInvalid = hint?.tone === "error";
  let boxClasses = "border-border";
  if (isInvalid) {
    boxClasses = "border-error";
  } else if (!disabled) {
    boxClasses +=
      " hover:border-border-strong focus-within:border-primary focus-within:ring-3 focus-within:ring-focus-ring";
  }

  return (
    <Field.Root invalid={isInvalid} disabled={disabled}>
      <Field.Label className={isLabelHidden ? "sr-only" : "mb-1.5 block text-sm/[17px] font-semibold"}>
        {label}
        {isOptional ? <span className="font-normal text-text-muted"> (optional)</span> : null}
      </Field.Label>
      <div className={`flex ${size === "small" ? "min-h-9.25 text-sm" : "min-h-11 text-base"} items-center rounded-control border bg-surface-soft ${boxClasses}`}>
        {startAdornment ? <div className="flex pl-3.5 text-text-muted">{startAdornment}</div> : null}
        <Field.Control
          {...inputProps}
          value={value}
          onValueChange={onChange}
          render={rows ? <textarea rows={rows.min} style={getTextAreaHeight(rows)} /> : undefined}
          className={`min-w-0 flex-1 self-stretch rounded-[inherit] border-0 bg-transparent font-sans text-[length:inherit] leading-[inherit] text-text-primary outline-none placeholder:text-text-muted placeholder:opacity-100 disabled:text-text-muted ${startAdornment ? "px-2" : "px-3.5"} ${rows ? "field-sizing-content resize-none py-2.5" : ""}`}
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

/** The lines plus the vertical padding (py-2.5). Browsers without field-sizing stay at the smaller height and scroll. */
function getTextAreaHeight({ min, max }: { min: number; max: number }): React.CSSProperties {
  return { minHeight: `calc(${min}lh + 1.25rem)`, maxHeight: `calc(${max}lh + 1.25rem)` };
}
