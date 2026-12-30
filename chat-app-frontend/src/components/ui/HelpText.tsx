import React from "react";

type HelpTextProps = Omit<React.ComponentProps<"p">, "className" | "style">;

/** Small muted text that explains something next to it. */
export function HelpText(props: HelpTextProps) {
  return <p {...props} className="text-[13px]/normal text-text-muted" />;
}
