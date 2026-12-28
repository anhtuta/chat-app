import React from "react";
import { Button as BaseButton } from "@base-ui/react/button";

const TONE_CLASSES = {
  neutral: "bg-transparent text-text-secondary disabled:text-text-primary/30 not-disabled:hover:bg-surface-hover",
  danger: "bg-transparent text-error disabled:text-text-primary/30 not-disabled:hover:bg-error/8",
  /** Filled, for the main action. */
  primary:
    "bg-primary text-on-primary not-disabled:hover:bg-[color-mix(in_srgb,var(--color-primary)_85%,var(--color-text-primary))] disabled:bg-disabled disabled:text-surface-raised",
};

const SIZE_CLASSES = {
  small: "size-7.5",
  medium: "size-9",
};

interface IconButtonProps extends Omit<BaseButton.Props, "className" | "style" | "aria-label"> {
  /** Names the button for screen readers, and is its tooltip unless `title` is set. */
  label: string;
  tone?: keyof typeof TONE_CLASSES;
  size?: keyof typeof SIZE_CLASSES;
  shape?: "round" | "square";
}

export function IconButton({
  label,
  title = label,
  tone = "neutral",
  size = "medium",
  shape = "round",
  ...props
}: IconButtonProps) {
  return (
    <BaseButton
      {...props}
      title={title}
      aria-label={label}
      className={`flex shrink-0 cursor-pointer items-center justify-center border-0 outline-link focus-visible:outline-2 disabled:cursor-default ${shape === "square" ? "rounded-control" : "rounded-full"} ${TONE_CLASSES[tone]} ${SIZE_CLASSES[size]}`}
    />
  );
}
