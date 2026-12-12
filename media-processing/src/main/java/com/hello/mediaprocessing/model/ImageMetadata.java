package com.hello.mediaprocessing.model;

/**
 * Captures the normalized metadata extracted from a local image source file.
 *
 * @param width display width in pixels, after EXIF rotation
 * @param height display height in pixels, after EXIF rotation
 * @param codec decoder name reported by ffprobe, for example {@code mjpeg}, {@code png} or {@code webp}
 * @param detectedMimeType MIME type derived from the codec, or the upload fallback when the codec is unknown
 * @param containerFormat container name reported by ffprobe
 */
public record ImageMetadata(
        int width,
        int height,
        String codec,
        String detectedMimeType,
        String containerFormat) {

    /**
     * Converts the image metadata into the metadata shape the backend callback already accepts.
     * TODO: rename the callback's {@code videoMetadata} to {@code mediaMetadata} if more media types reuse it.
     *
     * @return metadata with zero duration and no audio codec
     */
    public VideoMetadata toVideoMetadata() {
        return new VideoMetadata(0L, width, height, detectedMimeType, containerFormat, codec, null);
    }
}
