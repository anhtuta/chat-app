package com.hello.mediaprocessing.model;

/**
 * Result of the image pipeline for one attachment.
 *
 * @param metadata probed image metadata, or {@code null} when ffprobe could not read the file
 * @param thumbnailObjectKey uploaded grid thumbnail, or {@code null} when skipped
 * @param previewObjectKey uploaded in-bubble preview, or {@code null} when skipped
 */
public record ImageDerivativeOutcome(
        ImageMetadata metadata,
        String thumbnailObjectKey,
        String previewObjectKey) {
}
