import React, { useRef } from "react";
import { Popover as BasePopover } from "@base-ui/react/popover";
import { IconButton } from "./IconButton";

interface PopoverProps {
  /** Names both the button and the popover. */
  label: string;
  icon: React.ReactNode;
  children: React.ReactNode;
}

/** An icon button that opens a small dialog above it. For a plain list of actions, use Menu. */
export function Popover({ label, icon, children }: PopoverProps) {
  const popupRef = useRef<HTMLDivElement>(null);

  return (
    <BasePopover.Root>
      <BasePopover.Trigger render={<IconButton label={label} size="small" />}>{icon}</BasePopover.Trigger>
      <BasePopover.Portal>
        <BasePopover.Positioner side="top" align="end" className="outline-none">
          <BasePopover.Popup
            ref={popupRef}
            initialFocus={popupRef}
            aria-label={label}
            className="w-69 rounded-control border border-border bg-surface-raised p-3 text-text-primary shadow-[0_16px_40px_var(--color-shadow)] outline-none transition-opacity duration-100 data-ending-style:opacity-0 data-starting-style:opacity-0"
          >
            {children}
          </BasePopover.Popup>
        </BasePopover.Positioner>
      </BasePopover.Portal>
    </BasePopover.Root>
  );
}
