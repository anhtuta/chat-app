import React, { useRef } from "react";
import { Dialog as BaseDialog } from "@base-ui/react/dialog";
import { XIcon } from "lucide-react";
import { IconButton } from "./IconButton";

const SIZE_CLASSES = {
  small: "max-w-[444px]",
  medium: "max-w-[600px]",
};

interface DialogProps {
  open: boolean;
  title: string;
  /** Leave it out while the dialog must stay open, for example while saving. */
  onClose?: () => void;
  size?: keyof typeof SIZE_CLASSES;
  /** For forms: a close button in the header, and a line above the actions. */
  isForm?: boolean;
  /** The buttons at the bottom. They stay in place while the content scrolls. */
  actions: React.ReactNode;
  children: React.ReactNode;
}

export function Dialog({ open, title, onClose, size = "small", isForm = false, actions, children }: DialogProps) {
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
        {/* forceRender: Base UI leaves out the backdrop of a dialog inside another one. */}
        <BaseDialog.Backdrop
          forceRender
          className="fixed inset-0 bg-overlay transition-opacity duration-150 data-ending-style:opacity-0 data-starting-style:opacity-0"
        />
        <BaseDialog.Popup
          ref={popupRef}
          initialFocus={popupRef}
          className={`fixed top-1/2 left-1/2 flex max-h-[calc(100dvh-64px)] w-[calc(100vw-64px)] -translate-x-1/2 -translate-y-1/2 flex-col rounded-control bg-surface-raised text-text-primary shadow-[0_24px_60px_var(--color-shadow)] outline-none transition-opacity duration-150 data-ending-style:opacity-0 data-starting-style:opacity-0 ${SIZE_CLASSES[size]}`}
        >
          <div className="flex shrink-0 items-center justify-between gap-4 px-6 py-4">
            <BaseDialog.Title className="text-xl font-bold">{title}</BaseDialog.Title>
            {isForm ? (
              <IconButton label="Close" onClick={onClose} disabled={!onClose}>
                <XIcon size={20} />
              </IconButton>
            ) : null}
          </div>
          <div className="min-h-0 flex-1 overflow-y-auto px-6 pb-5">{children}</div>
          <div className={`flex shrink-0 justify-end gap-2 px-6 py-4 ${isForm ? "border-t border-border" : "pt-0"}`}>
            {actions}
          </div>
        </BaseDialog.Popup>
      </BaseDialog.Portal>
    </BaseDialog.Root>
  );
}
