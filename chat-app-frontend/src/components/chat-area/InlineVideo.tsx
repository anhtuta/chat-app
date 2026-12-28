import React from "react";
import type { ChatAttachment, MessageType } from "../../types/chat";
import MediaCard from "./MediaCard";
import { formatBytes, formatDuration, getAttachmentDisplayUrl } from "./mediaUtils";

interface InlineVideoProps {
  attachment: ChatAttachment | undefined;
  messageType: MessageType;
}

function InlineVideo({ attachment, messageType }: InlineVideoProps) {
  const videoUrl = getAttachmentDisplayUrl(messageType, attachment);
  if (!attachment) {
    return null;
  }

  const metadataParts = [
    attachment.durationMs ? formatDuration(attachment.durationMs) : "",
    attachment.sizeBytes ? formatBytes(attachment.sizeBytes) : "",
  ].filter(Boolean);

  return (
    <div className="inline-video-wrapper">
      <MediaCard>
        {videoUrl ? (
          <video
            className="max-h-80 min-h-45 w-full rounded-control bg-[black]"
            controls
            preload="metadata"
            poster={attachment.posterUrl || attachment.thumbnailUrl || undefined}
            src={videoUrl}
          />
        ) : (
          <p className="rounded-lg bg-surface-raised p-4 text-sm text-text-secondary">Video preview unavailable</p>
        )}
        <p className="text-xs/5 opacity-80">
          {attachment.originalFilename}
          {metadataParts.length ? ` • ${metadataParts.join(" • ")}` : ""}
        </p>
      </MediaCard>
    </div>
  );
}

export default InlineVideo;
