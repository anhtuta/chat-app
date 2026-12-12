package com.hello.mediaprocessing.service;

import com.hello.mediaprocessing.model.ImageMetadata;
import java.nio.file.Path;

/**
 * Reads display dimensions and format details from a local image file.
 */
public interface ImageMetadataExtractor {

    /**
     * Probes the given image.
     *
     * @param localFile local image file inside the worker workspace
     * @param fallbackMimeType MIME type declared at upload, used when the codec is unknown
     * @return normalized image metadata
     * @throws com.hello.mediaprocessing.exception.ImageProcessingException when the file cannot be probed
     */
    ImageMetadata extract(Path localFile, String fallbackMimeType);
}
