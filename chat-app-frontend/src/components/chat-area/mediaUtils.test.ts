import {
  getImageAspectRatio,
  getImageTileUrl,
  getPreferredVideoPlaybackUrl,
  getProcessingIndicator,
  MESSAGE_TYPES,
} from "./mediaUtils";
import type { ChatAttachment, ChatMessage } from "../../types/chat";

const attachment: ChatAttachment = {
  playbackUrl: "https://media.example/video.mp4",
  videoSources: [
    {
      url: "https://media.example/video.mp4",
      mimeType: "video/mp4",
      height: 1080,
      role: "CANONICAL",
    },
    {
      url: "https://media.example/video.480p.mp4",
      mimeType: "video/mp4",
      height: 480,
      role: "MOBILE",
    },
  ],
};

test("prefers the mobile rendition on narrow viewports", () => {
  expect(getPreferredVideoPlaybackUrl(attachment, { viewportWidth: 390 }))
    .toBe("https://media.example/video.480p.mp4");
});

test("prefers the mobile rendition when data saver is enabled", () => {
  expect(getPreferredVideoPlaybackUrl(attachment, { viewportWidth: 1440, saveData: true }))
    .toBe("https://media.example/video.480p.mp4");
});

test("keeps canonical playback on a wide fast connection", () => {
  expect(getPreferredVideoPlaybackUrl(attachment, {
    viewportWidth: 1440,
    saveData: false,
    effectiveType: "4g",
  })).toBe("https://media.example/video.mp4");
});

test("falls back to playbackUrl when no rendition list is available", () => {
  expect(getPreferredVideoPlaybackUrl(
    { playbackUrl: "https://media.example/fallback.mp4" },
    { viewportWidth: 390 },
  )).toBe("https://media.example/fallback.mp4");
});

const processedImage: ChatAttachment = {
  contentUrl: "https://media.example/photo.jpg",
  thumbnailUrl: "https://media.example/photo.thumbnail.jpg",
  previewUrl: "https://media.example/photo.preview.jpg",
  width: 3000,
  height: 4000,
};

test("uses the thumbnail for a tile in a multi-image grid", () => {
  expect(getImageTileUrl(processedImage, true)).toBe("https://media.example/photo.thumbnail.jpg");
});

test("uses the preview for a single image", () => {
  expect(getImageTileUrl(processedImage, false)).toBe("https://media.example/photo.preview.jpg");
});

test("falls back to the original when a derivative was skipped", () => {
  const smallImage: ChatAttachment = { contentUrl: "https://media.example/small.png" };
  expect(getImageTileUrl(smallImage, true)).toBe("https://media.example/small.png");
  expect(getImageTileUrl(smallImage, false)).toBe("https://media.example/small.png");
});

test("prefers the local preview of an upload still in progress", () => {
  expect(getImageTileUrl({ ...processedImage, localPreviewUrl: "blob:local" }, true)).toBe("blob:local");
});

test("reserves the aspect ratio only when both dimensions are known", () => {
  expect(getImageAspectRatio(processedImage)).toBe("3000 / 4000");
  expect(getImageAspectRatio({ width: 3000 })).toBeUndefined();
});

test("shows no processing banner for images", () => {
  const message = {
    messageType: MESSAGE_TYPES.IMAGE,
    attachments: [{ status: "PROCESSING_PENDING" }, { status: "PROCESSING_FAILED" }],
  } as ChatMessage;
  expect(getProcessingIndicator(message)).toBeNull();
});

test("still shows the processing banner for videos", () => {
  const message = {
    messageType: MESSAGE_TYPES.VIDEO,
    attachments: [{ status: "PROCESSING_PENDING" }],
  } as ChatMessage;
  expect(getProcessingIndicator(message)?.label).toBe("Processing media");
});
