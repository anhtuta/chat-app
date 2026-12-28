import React from "react";
import { Alert } from "./Alert";
import { Button } from "./Button";
import { Dialog } from "./Dialog";

interface ConfirmDialogProps {
  open: boolean;
  title: string;
  confirmLabel: string;
  /** Tooltip and accessible name of the confirm button, when its label is not clear alone. */
  confirmTitle?: string;
  /** Leave it out when the action isn't possible; the dialog then only offers Cancel. */
  onConfirm?: () => void;
  onClose: () => void;
  /** The action is running: the dialog can't be closed and the buttons are disabled. */
  isBusy?: boolean;
  isDangerous?: boolean;
  error?: string;
  children: React.ReactNode;
}

/** Asks before an action. */
export function ConfirmDialog({
  open,
  title,
  confirmLabel,
  confirmTitle,
  onConfirm,
  onClose,
  isBusy = false,
  isDangerous = false,
  error,
  children,
}: ConfirmDialogProps) {
  return (
    <Dialog
      open={open}
      title={title}
      onClose={isBusy ? undefined : onClose}
      actions={
        <>
          <Button variant="text" onClick={onClose} disabled={isBusy}>
            Cancel
          </Button>
          {onConfirm ? (
            <Button
              tone={isDangerous ? "danger" : "primary"}
              onClick={onConfirm}
              disabled={isBusy}
              title={confirmTitle}
              aria-label={confirmTitle}
            >
              {confirmLabel}
            </Button>
          ) : null}
        </>
      }
    >
      <div className="flex flex-col gap-4 text-base/normal text-text-secondary">
        {error ? <Alert tone="error">{error}</Alert> : null}
        {children}
      </div>
    </Dialog>
  );
}
