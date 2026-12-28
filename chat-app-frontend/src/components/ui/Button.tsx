import React from "react";
import { Button as BaseButton } from "@base-ui/react/button";

const VARIANT_CLASSES = {
  primary:
    "border-0 bg-primary text-on-primary not-disabled:hover:bg-[color-mix(in_srgb,var(--color-primary)_85%,var(--color-text-primary))] disabled:bg-text-primary/12",
  outlined: "border border-primary/50 bg-transparent text-link not-disabled:hover:bg-link/8 disabled:border-border",
  text: "border-0 bg-transparent text-link not-disabled:hover:bg-link/8",
};

const SIZE_CLASSES = {
  small: "px-1.5 py-1 text-[13px]",
  medium: "min-h-9 px-4 py-1.5 text-sm",
  large: "min-h-10.5 px-5.5 py-2 text-[15px]",
};

export interface ButtonStyleProps {
  variant?: keyof typeof VARIANT_CLASSES;
  size?: keyof typeof SIZE_CLASSES;
  fullWidth?: boolean;
}

/** The look of a button, shared with ButtonLink. */
export function getButtonClasses({ variant = "primary", size = "medium", fullWidth = false }: ButtonStyleProps) {
  return `flex ${fullWidth ? "w-full" : "w-fit"} cursor-pointer items-center justify-center rounded-control font-sans font-medium outline-offset-2 outline-link focus-visible:outline-2 disabled:cursor-default disabled:text-text-primary/30 ${VARIANT_CLASSES[variant]} ${SIZE_CLASSES[size]}`;
}

// No className: a new look is a new variant here, so buttons stay the same everywhere.
type ButtonProps = Omit<BaseButton.Props, "className" | "style"> & ButtonStyleProps;

export function Button({ variant, size, fullWidth, ...props }: ButtonProps) {
  return <BaseButton {...props} className={getButtonClasses({ variant, size, fullWidth })} />;
}
