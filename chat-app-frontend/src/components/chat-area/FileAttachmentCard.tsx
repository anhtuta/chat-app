import React from "react";
import type { ChatAttachment } from "../../types/chat";
import MediaCard from "./MediaCard";
import { formatBytes } from "./mediaUtils";

interface FileAttachmentCardProps {
  attachment: ChatAttachment | undefined;
}

function FileAttachmentCard({ attachment }: FileAttachmentCardProps) {
  if (!attachment) {
    return null;
  }

  const downloadUrl = attachment.downloadUrl || attachment.contentUrl;

  return (
    <div className="file-attachment-card-wrapper">
      <MediaCard>
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="min-w-0">
            <p className="text-sm font-semibold wrap-break-word">{attachment.originalFilename || "Attachment"}</p>
            <p className="text-xs/5 opacity-80">{formatBytes(attachment.sizeBytes)}</p>
          </div>
          {downloadUrl ? (
            <div className="flex flex-wrap gap-3 text-[13px]">
              <a href={downloadUrl} target="_blank" rel="noreferrer" className="text-inherit underline">
                Open
              </a>
              <a href={downloadUrl} download className="text-inherit underline">
                Download
              </a>
            </div>
          ) : null}
        </div>
      </MediaCard>
    </div>
  );
}

export default FileAttachmentCard;
