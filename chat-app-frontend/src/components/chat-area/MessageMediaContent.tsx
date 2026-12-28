import React from "react";
import { getProcessingIndicator, MESSAGE_TYPES } from "./mediaUtils";
import type { DisplayChatMessage } from "./displayChatMessage";
import ImageGallery from "./ImageGallery";
import InlineVideo from "./InlineVideo";
import InlineAudio from "./InlineAudio";
import FileAttachmentCard from "./FileAttachmentCard";
import LocalUploadStatus from "./LocalUploadStatus";

interface MessageMediaContentProps {
  message: DisplayChatMessage;
  onRetryPendingMessage?: (localId: string) => void;
  onCancelPendingMessage?: (localId: string) => void;
  onDismissPendingMessage?: (localId: string) => void;
}

function MessageMediaContent({
  message,
  onRetryPendingMessage,
  onCancelPendingMessage,
  onDismissPendingMessage,
}: MessageMediaContentProps) {
  const messageType = message.messageType || MESSAGE_TYPES.TEXT;
  const attachments = Array.isArray(message.attachments) ? message.attachments : [];
  const localUploadState = message.localUploadState || null;
  const processingIndicator = getProcessingIndicator(message);

  return (
    <div className="message-media-content-wrapper flex flex-col gap-2.5">
      {messageType === MESSAGE_TYPES.IMAGE && (
        <ImageGallery attachments={attachments} />
      )}
      {messageType === MESSAGE_TYPES.VIDEO && (
        <InlineVideo attachment={attachments[0]} messageType={messageType} />
      )}
      {messageType === MESSAGE_TYPES.AUDIO && (
        <InlineAudio attachment={attachments[0]} messageType={messageType} />
      )}
      {messageType === MESSAGE_TYPES.FILE && (
        <FileAttachmentCard attachment={attachments[0]} />
      )}
      {processingIndicator && (
        <div
          className={`flex flex-col gap-1.5 rounded-lg p-2.5 text-xs/5 ${processingIndicator.tone === "error" ? "bg-warning-bg text-warning-text" : "bg-[rgb(255_255_255/0.12)] group-data-[side=other]/bubble:bg-surface"}`}
        >
          <p className="font-semibold">{processingIndicator.label}</p>
          <p className="opacity-85">{processingIndicator.description}</p>
        </div>
      )}
      {localUploadState && (
        <LocalUploadStatus
          message={message}
          localUploadState={localUploadState}
          onRetryPendingMessage={onRetryPendingMessage}
          onCancelPendingMessage={onCancelPendingMessage}
          onDismissPendingMessage={onDismissPendingMessage}
        />
      )}
    </div>
  );
}

export default MessageMediaContent;
