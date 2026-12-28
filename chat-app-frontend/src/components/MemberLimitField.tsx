import React from "react";
import { isAllowedMaxMembersInput } from "../utils/groupMemberLimit";
import { TextField, type TextFieldHint } from "./ui/TextField";

interface MemberLimitFieldProps {
  value: string;
  onChange: (value: string) => void;
  placeholder: string;
  min: number;
  disabled?: boolean;
  hint?: TextFieldHint | null;
}

/** A group's member limit. Only takes whole numbers. */
function MemberLimitField({ value, onChange, ...fieldProps }: MemberLimitFieldProps) {
  return (
    <div className="member-limit-field-wrapper">
      <TextField
        {...fieldProps}
        label="Member limit"
        type="number"
        step={1}
        inputMode="numeric"
        value={value}
        onChange={(next) => {
          if (isAllowedMaxMembersInput(next)) {
            onChange(next);
          }
        }}
        onKeyDown={(event) => {
          if (["e", "E", "+", "-", "."].includes(event.key)) {
            event.preventDefault();
          }
        }}
      />
    </div>
  );
}

export default MemberLimitField;
