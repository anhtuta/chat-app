import React from "react";

type CheckboxProps = Omit<React.ComponentProps<"input">, "type" | "className" | "style">;

/** A native checkbox in the theme's color. Put it inside a `<label>`. */
export function Checkbox(props: CheckboxProps) {
  return (
    <input
      {...props}
      type="checkbox"
      className="size-4.5 shrink-0 cursor-pointer accent-primary outline-offset-2 outline-link focus-visible:outline-2 disabled:cursor-default dark:scheme-dark"
    />
  );
}
