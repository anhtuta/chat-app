import React, { useRef } from "react";
import { Dialog as BaseDialog } from "@base-ui/react/dialog";
import { XIcon } from "lucide-react";
import { HelpText } from "./HelpText";
import { IconButton } from "./IconButton";

interface SidePanelProps {
  open: boolean;
  title: string;
  subtitle: string;
  /** Shown before the title. */
  avatar: React.ReactNode;
  closeLabel: string;
  /** Leave it out while the panel must stay open, for example while saving. */
  onClose?: () => void;
  children: React.ReactNode;
}

/** A dialog that slides in from the right and fills the height of the screen. */
export function SidePanel({ open, title, subtitle, avatar, closeLabel, onClose, children }: SidePanelProps) {
  const popupRef = useRef<HTMLDivElement>(null);

  return (
    <BaseDialog.Root
      open={open}
      onOpenChange={(nextOpen) => {
        if (!nextOpen) {
          onClose?.();
        }
      }}
    >
      <BaseDialog.Portal>
        {/* Lighter than behind a dialog, so the chat stays readable next to the panel. */}
        <BaseDialog.Backdrop className="fixed inset-0 bg-overlay/55 transition-opacity duration-200 data-ending-style:opacity-0 data-starting-style:opacity-0" />
        <BaseDialog.Popup
          ref={popupRef}
          initialFocus={popupRef}
          className="fixed inset-y-0 right-0 flex w-120 max-w-full flex-col border-l border-border bg-surface-raised text-text-primary shadow-[-16px_0_40px_var(--color-shadow)] outline-none transition-transform duration-200 data-ending-style:translate-x-full data-starting-style:translate-x-full"
        >
          <div className="flex items-center gap-3 px-5 pt-5">
            {avatar}
            <div className="min-w-0 flex-1">
              <BaseDialog.Title className="truncate text-lg/[22px] font-bold" title={title}>
                {title}
              </BaseDialog.Title>
              <HelpText>{subtitle}</HelpText>
            </div>
            <IconButton label={closeLabel} onClick={onClose} disabled={!onClose}>
              <XIcon size={20} />
            </IconButton>
          </div>
          {children}
        </BaseDialog.Popup>
      </BaseDialog.Portal>
    </BaseDialog.Root>
  );
}
