import React from "react";
import { Button as BaseButton } from "@base-ui/react/button";

const TONE_CLASSES = {
  neutral: "text-text-secondary not-disabled:hover:bg-surface-hover",
  danger: "text-error not-disabled:hover:bg-error/8",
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
}

export function IconButton({ label, title = label, tone = "neutral", size = "medium", ...props }: IconButtonProps) {
  return (
    <BaseButton
      {...props}
      title={title}
      aria-label={label}
      className={`flex shrink-0 cursor-pointer items-center justify-center rounded-full border-0 bg-transparent outline-link focus-visible:outline-2 disabled:cursor-default disabled:text-text-primary/30 ${TONE_CLASSES[tone]} ${SIZE_CLASSES[size]}`}
    />
  );
}
