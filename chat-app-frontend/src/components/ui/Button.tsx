import React from "react";
import { Button as BaseButton } from "@base-ui/react/button";

const VARIANT_CLASSES = {
  primary:
    "min-h-10.5 px-5.5 py-2 text-[15px] bg-primary text-on-primary not-disabled:hover:bg-[color-mix(in_srgb,var(--color-primary)_85%,var(--color-text-primary))] disabled:bg-text-primary/12 disabled:text-text-primary/30",
  text: "px-1.5 py-1 text-[13px] bg-transparent text-link not-disabled:hover:bg-link/8 disabled:text-text-primary/30",
};

// No className: a new look is a new variant here, so buttons stay the same everywhere.
interface ButtonProps extends Omit<BaseButton.Props, "className" | "style"> {
  variant?: keyof typeof VARIANT_CLASSES;
  fullWidth?: boolean;
}

export function Button({ variant = "primary", fullWidth = false, ...props }: ButtonProps) {
  return (
    <BaseButton
      {...props}
      className={`flex ${fullWidth ? "w-full" : "w-fit"} cursor-pointer items-center justify-center rounded-control border-0 font-sans font-medium outline-offset-2 outline-link focus-visible:outline-2 disabled:cursor-default ${VARIANT_CLASSES[variant]}`}
    />
  );
}
