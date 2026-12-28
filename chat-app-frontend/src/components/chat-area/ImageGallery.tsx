import React, { useMemo, useState } from "react";
import type { ChatAttachment } from "../../types/chat";
import { getAttachmentDisplayUrl, getImageAspectRatio, getImageTileUrl, MESSAGE_TYPES } from "./mediaUtils";
import ImagePreview, { type ImagePreviewItem } from "./ImagePreview";

interface ImageGalleryProps {
  attachments: ChatAttachment[];
}

/** Lightbox URL: always the full original. */
function resolvePreviewUrl(attachment: ChatAttachment): string | null {
  return (
    attachment.contentUrl
    || getAttachmentDisplayUrl(MESSAGE_TYPES.IMAGE, attachment)
    || null
  );
}

function ImageGallery({ attachments }: ImageGalleryProps) {
  const [previewIndex, setPreviewIndex] = useState<number | null>(null);
  const inGrid = attachments.length > 1;

  const previewImages = useMemo(() => {
    const items: Array<ImagePreviewItem & { sourceIndex: number }> = [];
    attachments.forEach((attachment, index) => {
      const url = resolvePreviewUrl(attachment);
      if (!url) {
        return;
      }
      items.push({
        url,
        alt: attachment.originalFilename || `Image ${index + 1}`,
        originalFilename: attachment.originalFilename || null,
        sourceIndex: index,
      });
    });
    return items;
  }, [attachments]);

  const openPreview = (attachmentIndex: number) => {
    const previewPosition = previewImages.findIndex((item) => item.sourceIndex === attachmentIndex);
    if (previewPosition < 0) {
      return;
    }
    setPreviewIndex(previewPosition);
  };

  return (
    <div className="image-gallery-wrapper">
      <div className={`grid gap-2 ${inGrid ? "grid-cols-2" : "grid-cols-1"}`}>
        {attachments.map((attachment, index) => {
          const imageUrl = getImageTileUrl(attachment, inGrid);
          const canPreview = Boolean(resolvePreviewUrl(attachment));

          return (
            <button
              key={attachment.id || `${attachment.originalFilename}-${index}`}
              type="button"
              className="block w-full cursor-pointer border-0 bg-transparent text-inherit outline-offset-2 outline-link focus-visible:outline-2 disabled:cursor-default"
              onClick={() => openPreview(index)}
              disabled={!canPreview}
              title={canPreview ? "View image" : "Image unavailable"}
              aria-label={canPreview ? "View image" : "Image unavailable"}
            >
              {imageUrl ? (
                <img
                  src={imageUrl}
                  alt={attachment.originalFilename || `Image ${index + 1}`}
                  className="max-h-65 min-h-30 w-full rounded-control bg-surface-raised object-cover"
                  style={{ aspectRatio: getImageAspectRatio(attachment) }}
                  loading="lazy"
                />
              ) : (
                <span className="flex max-h-65 min-h-30 w-full items-center justify-center rounded-control bg-surface-raised p-4 font-sans text-xs/5 text-text-secondary">
                  {attachment.originalFilename || "Image unavailable"}
                </span>
              )}
            </button>
          );
        })}
      </div>

      <ImagePreview
        open={previewIndex !== null}
        images={previewImages}
        currentIndex={previewIndex ?? 0}
        onClose={() => setPreviewIndex(null)}
        onCurrentIndexChange={setPreviewIndex}
      />
    </div>
  );
}

export default ImageGallery;
