import React from "react";
import { render, screen } from "@testing-library/react";
import ImageGallery from "./ImageGallery";
import type { ChatAttachment } from "../../types/chat";

function image(name: string): ChatAttachment {
  return {
    id: name.length,
    originalFilename: `${name}.jpg`,
    contentUrl: `https://media.example/${name}.jpg`,
    thumbnailUrl: `https://media.example/${name}.thumbnail.jpg`,
    previewUrl: `https://media.example/${name}.preview.jpg`,
    width: 3000,
    height: 4000,
  };
}

test("renders thumbnails in a multi-image grid", () => {
  render(<ImageGallery attachments={[image("a"), image("bb")]} />);

  expect(screen.getByAltText("a.jpg")).toHaveAttribute("src", "https://media.example/a.thumbnail.jpg");
  expect(screen.getByAltText("bb.jpg")).toHaveAttribute("src", "https://media.example/bb.thumbnail.jpg");
});

test("renders the preview for a single image and reserves its aspect ratio", () => {
  render(<ImageGallery attachments={[image("a")]} />);

  const img = screen.getByAltText("a.jpg");
  expect(img).toHaveAttribute("src", "https://media.example/a.preview.jpg");
  expect(img.style.aspectRatio).toBe("3000 / 4000");
});
