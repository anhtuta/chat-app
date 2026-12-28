import React from "react";
import type { ChatAttachment, MessageType } from "../../types/chat";
import MediaCard from "./MediaCard";
import { formatBytes, getAttachmentDisplayUrl } from "./mediaUtils";

interface InlineAudioProps {
  attachment: ChatAttachment | undefined;
  messageType: MessageType;
}

function InlineAudio({ attachment, messageType }: InlineAudioProps) {
  const audioUrl = getAttachmentDisplayUrl(messageType, attachment);
  if (!attachment) {
    return null;
  }

  return (
    <div className="inline-audio-wrapper">
      <MediaCard>
        {audioUrl ? (
          <audio className="w-full" controls preload="metadata" src={audioUrl}>
            <track kind="captions" />
          </audio>
        ) : (
          <p className="rounded-lg bg-surface-raised p-4 text-sm text-text-secondary">Audio preview unavailable</p>
        )}
        <p className="text-xs/5 opacity-80">
          {attachment.originalFilename} {attachment.sizeBytes ? `• ${formatBytes(attachment.sizeBytes)}` : ""}
        </p>
      </MediaCard>
    </div>
  );
}

export default InlineAudio;
