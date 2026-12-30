import React from "react";
import type { LocalUploadState } from "../../types/chat";
import { Button } from "../ui/Button";
import { ProgressBar } from "../ui/ProgressBar";
import { getLocalUploadStatusCopy, LOCAL_UPLOAD_STATUSES } from "./mediaUtils";
import { getPendingLocalId, type DisplayChatMessage } from "./displayChatMessage";

interface LocalUploadStatusProps {
  message: DisplayChatMessage;
  localUploadState: LocalUploadState;
  onRetryPendingMessage?: (localId: string) => void;
  onCancelPendingMessage?: (localId: string) => void;
  onDismissPendingMessage?: (localId: string) => void;
}

function LocalUploadStatus({
  message,
  localUploadState,
  onRetryPendingMessage,
  onCancelPendingMessage,
  onDismissPendingMessage,
}: LocalUploadStatusProps) {
  const statusCopy = getLocalUploadStatusCopy(localUploadState.status);
  const isUploading =
    localUploadState.status === LOCAL_UPLOAD_STATUSES.UPLOAD_IN_PROGRESS
    || localUploadState.status === LOCAL_UPLOAD_STATUSES.FINALIZING;
  const showRetry =
    localUploadState.status === LOCAL_UPLOAD_STATUSES.UPLOAD_FAILED
    || localUploadState.status === LOCAL_UPLOAD_STATUSES.CANCELED;
  const progressPercent = Math.max(0, Math.min(100, Number(localUploadState.progressPercent || 0)));
  const localId = getPendingLocalId(message);

  return (
    <div className="local-upload-status-wrapper">
      <div className="flex flex-col gap-1.5 rounded-lg border border-[rgb(255_255_255/0.15)] p-2.5 text-xs/5 group-data-[side=other]/bubble:border-border group-data-[side=other]/bubble:bg-surface">
        <p className="font-semibold">{statusCopy.title}</p>
        <p className="opacity-85">{localUploadState.errorMessage || statusCopy.description}</p>
        {isUploading ? (
          <>
            <ProgressBar label="Upload progress" value={progressPercent} />
            <p className="opacity-85">{Math.round(progressPercent)}%</p>
          </>
        ) : null}
        <div className="flex flex-wrap gap-2">
          {showRetry && localId ? (
            <Button
              variant="plain"
              size="small"
              onClick={() => onRetryPendingMessage?.(localId)}
              title="Retry upload"
              aria-label="Retry upload"
            >
              Retry
            </Button>
          ) : null}
          {isUploading && localId ? (
            <Button
              variant="plain"
              size="small"
              onClick={() => onCancelPendingMessage?.(localId)}
              title="Cancel upload"
              aria-label="Cancel upload"
            >
              Cancel
            </Button>
          ) : null}
          {!isUploading && localId ? (
            <Button
              variant="plain"
              size="small"
              onClick={() => onDismissPendingMessage?.(localId)}
              title="Dismiss upload"
              aria-label="Dismiss upload"
            >
              Dismiss
            </Button>
          ) : null}
        </div>
      </div>
    </div>
  );
}

export default LocalUploadStatus;
