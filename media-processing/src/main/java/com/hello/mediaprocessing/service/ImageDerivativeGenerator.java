package com.hello.mediaprocessing.service;

import com.hello.mediaprocessing.model.ImageMetadata;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Produces a downscaled JPEG copy of an image on the local worker filesystem.
 */
public interface ImageDerivativeGenerator {

    /**
     * Writes a JPEG whose longest edge is at most {@code maxEdge}, or skips it when the source already fits.
     *
     * @param sourceFile local source image
     * @param outputFile destination JPEG path
     * @param metadata probed display dimensions of the source
     * @param maxEdge maximum length of the longest edge in pixels
     * @return generated file, or empty when the source is not larger than {@code maxEdge}
     * @throws com.hello.mediaprocessing.exception.ImageProcessingException when ffmpeg fails
     */
    Optional<Path> generate(Path sourceFile, Path outputFile, ImageMetadata metadata, int maxEdge);
}
