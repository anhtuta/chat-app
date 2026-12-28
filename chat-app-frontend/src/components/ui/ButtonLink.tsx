import React from "react";
import { Link, type LinkProps } from "react-router-dom";
import { getButtonClasses, type ButtonStyleProps } from "./Button";

type ButtonLinkProps = Omit<LinkProps, "className" | "style"> & ButtonStyleProps;

/** Goes to another page but looks like a button. It stays a link for screen readers and "open in new tab". */
export function ButtonLink({ variant, tone, size, fullWidth, ...props }: ButtonLinkProps) {
  return <Link {...props} className={`no-underline ${getButtonClasses({ variant, tone, size, fullWidth })}`} />;
}
