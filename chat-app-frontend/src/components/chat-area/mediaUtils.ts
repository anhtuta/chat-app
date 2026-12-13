import type {
  ChatAttachment,
  ChatMessage,
  LocalUploadStatus,
  MediaMessageType,
  MessageType,
  ProcessingIndicator,
} from "../../types/chat";

export const MESSAGE_TYPES = {
  TEXT: "TEXT",
  IMAGE: "IMAGE",
  VIDEO: "VIDEO",
  AUDIO: "AUDIO",
  FILE: "FILE",
  SYSTEM: "SYSTEM",
} as const satisfies Record<string, MessageType>;

export const LOCAL_UPLOAD_STATUSES = {
  UPLOAD_IN_PROGRESS: "UPLOAD_IN_PROGRESS",
  FINALIZING: "FINALIZING",
  UPLOAD_FAILED: "UPLOAD_FAILED",
  CANCELED: "CANCELED",
} as const satisfies Record<string, LocalUploadStatus>;

export interface LocalUploadStatusCopy {
  title: string;
  description: string;
}

export interface VideoPlaybackEnvironment {
  viewportWidth?: number;
  saveData?: boolean;
  effectiveType?: string;
}

export function isMediaMessageType(messageType: MessageType | string | null | undefined): boolean {
  return (
    messageType === MESSAGE_TYPES.IMAGE ||
    messageType === MESSAGE_TYPES.VIDEO ||
    messageType === MESSAGE_TYPES.AUDIO ||
    messageType === MESSAGE_TYPES.FILE
  );
}

export function resolveMessageTypeFromFiles(files: File[]): MediaMessageType | null {
  if (!files.length) {
    return null;
  }

  const everyImage = files.every((file) => (file.type || "").startsWith("image/"));
  if (files.length > 1) {
    return everyImage ? MESSAGE_TYPES.IMAGE : null;
  }

  const [file] = files;
  const mimeType = file.type || "";
  if (mimeType.startsWith("image/")) {
    return MESSAGE_TYPES.IMAGE;
  }
  if (mimeType.startsWith("video/")) {
    return MESSAGE_TYPES.VIDEO;
  }
  if (mimeType.startsWith("audio/")) {
    return MESSAGE_TYPES.AUDIO;
  }
  return MESSAGE_TYPES.FILE;
}

export function validateSelectedFiles(files: File[]): string | null {
  if (!files.length) {
    return "Choose at least one file.";
  }

  const messageType = resolveMessageTypeFromFiles(files);
  if (!messageType) {
    return "Only image batches are supported. Video, audio, and file messages must contain exactly one attachment.";
  }

  return null;
}

export function isPreviewableFile(file: File | null | undefined): boolean {
  const mimeType = file?.type || "";
  return (
    mimeType.startsWith("image/") ||
    mimeType.startsWith("video/") ||
    mimeType.startsWith("audio/")
  );
}

export function formatBytes(bytes: number | string | null | undefined): string {
  if (bytes === undefined || bytes === null || Number.isNaN(Number(bytes))) {
    return "";
  }

  const value = Number(bytes);
  if (value < 1024) {
    return `${value} B`;
  }

  const units = ["KB", "MB", "GB", "TB"];
  let unitIndex = -1;
  let size = value;

  while (size >= 1024 && unitIndex < units.length - 1) {
    size /= 1024;
    unitIndex += 1;
  }

  return `${size.toFixed(size >= 10 ? 0 : 1)} ${units[unitIndex]}`;
}

export function formatDuration(durationMs: number | null | undefined): string {
  if (durationMs === undefined || durationMs === null || Number.isNaN(Number(durationMs))) {
    return "";
  }

  const totalSeconds = Math.round(Number(durationMs) / 1000);
  if (totalSeconds < 0) {
    return "";
  }
  const seconds = totalSeconds % 60;
  const minutes = Math.floor(totalSeconds / 60) % 60;
  const hours = Math.floor(totalSeconds / 3600);

  if (hours > 0) {
    return `${hours}:${String(minutes).padStart(2, "0")}:${String(seconds).padStart(2, "0")}`;
  }
  return `${minutes}:${String(seconds).padStart(2, "0")}`;
}

export function getPreferredVideoPlaybackUrl(
  attachment: ChatAttachment | null | undefined,
  environment: VideoPlaybackEnvironment = readVideoPlaybackEnvironment(),
): string | null {
  if (!attachment) {
    return null;
  }
  if (attachment.localPreviewUrl) {
    return attachment.localPreviewUrl;
  }

  const sources = Array.isArray(attachment.videoSources) ? attachment.videoSources : [];
  const mobileSource = sources.find((source) => source.role === "MOBILE")
    || sources.find((source) => source.height != null && source.height <= 480);
  const shouldPreferMobile = environment.saveData === true
    || ["slow-2g", "2g", "3g"].includes(environment.effectiveType || "")
    || (environment.viewportWidth != null && environment.viewportWidth <= 768);

  if (shouldPreferMobile && mobileSource?.url) {
    return mobileSource.url;
  }

  const canonicalSource = sources.find((source) => source.role === "CANONICAL");
  return attachment.playbackUrl
    || canonicalSource?.url
    || attachment.transcodedUrl
    || attachment.contentUrl
    || mobileSource?.url
    || null;
}

function readVideoPlaybackEnvironment(): VideoPlaybackEnvironment {
  const connection = typeof navigator === "undefined"
    ? undefined
    : (navigator as Navigator & {
      connection?: { saveData?: boolean; effectiveType?: string };
    }).connection;

  return {
    viewportWidth: typeof window === "undefined" ? undefined : window.innerWidth,
    saveData: connection?.saveData,
    effectiveType: connection?.effectiveType,
  };
}

export function getAttachmentDisplayUrl(
  messageType: MessageType | string,
  attachment: ChatAttachment | null | undefined,
): string | null {
  if (!attachment) {
    return null;
  }

  if (attachment.localPreviewUrl) {
    return attachment.localPreviewUrl;
  }

  if (messageType === MESSAGE_TYPES.IMAGE) {
    return attachment.previewUrl || attachment.thumbnailUrl || attachment.contentUrl || null;
  }

  if (messageType === MESSAGE_TYPES.VIDEO) {
    return getPreferredVideoPlaybackUrl(attachment);
  }

  if (messageType === MESSAGE_TYPES.AUDIO) {
    return attachment.playbackUrl || attachment.transcodedUrl || attachment.contentUrl || null;
  }

  return attachment.contentUrl || null;
}

/**
 * URL for an image tile in a chat bubble: the small thumbnail in a multi-image grid, the preview for a single
 * image, and the original when the worker skipped that derivative (small image, unsupported format, not processed).
 */
export function getImageTileUrl(attachment: ChatAttachment | null | undefined, inGrid: boolean): string | null {
  if (!attachment) {
    return null;
  }
  if (attachment.localPreviewUrl) {
    return attachment.localPreviewUrl;
  }
  const derivedUrl = inGrid ? attachment.thumbnailUrl : attachment.previewUrl;
  return derivedUrl || attachment.contentUrl || null;
}

/**
 * CSS aspect ratio from the attachment's display size, so a tile keeps its final height while the image loads.
 */
export function getImageAspectRatio(attachment: ChatAttachment | null | undefined): string | undefined {
  const width = attachment?.width;
  const height = attachment?.height;
  if (!width || !height || width <= 0 || height <= 0) {
    return undefined;
  }
  return `${width} / ${height}`;
}

/**
 * Banner shown while a video is processed. Images get none: the original is visible from the start.
 */
export function getProcessingIndicator(message: ChatMessage | null | undefined): ProcessingIndicator | null {
  if (!message || !Array.isArray(message.attachments)) {
    return null;
  }

  if (message.messageType !== MESSAGE_TYPES.VIDEO) {
    return null;
  }

  const statuses = message.attachments
    .map((attachment) => attachment?.status)
    .filter(Boolean);

  if (!statuses.length) {
    return null;
  }

  if (statuses.some((status) => status === "PROCESSING_FAILED")) {
    return {
      tone: "error",
      label: "Processing failed",
      description: "The original upload is still available, but optimized previews could not be prepared.",
    };
  }

  if (
    statuses.some(
      (status) => status === "PROCESSING_PENDING" || status === "PROCESSING_IN_PROGRESS",
    )
  ) {
    return {
      tone: "info",
      label: "Processing media",
      description: "Preview quality may improve after background processing finishes.",
    };
  }

  return null;
}

export function getLocalUploadStatusCopy(
  status: LocalUploadStatus | string,
): LocalUploadStatusCopy {
  switch (status) {
    case LOCAL_UPLOAD_STATUSES.FINALIZING:
      return {
        title: "Publishing message",
        description: "Upload finished. Waiting for the backend to create the final chat message.",
      };
    case LOCAL_UPLOAD_STATUSES.UPLOAD_FAILED:
      return {
        title: "Upload failed",
        description: "You can retry this upload or dismiss the placeholder.",
      };
    case LOCAL_UPLOAD_STATUSES.CANCELED:
      return {
        title: "Upload canceled",
        description: "The media message was not published.",
      };
    case LOCAL_UPLOAD_STATUSES.UPLOAD_IN_PROGRESS:
    default:
      return {
        title: "Uploading media",
        description: "Your file is being uploaded directly to object storage.",
      };
  }
}
