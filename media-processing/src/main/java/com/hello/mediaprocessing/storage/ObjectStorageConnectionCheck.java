package com.hello.mediaprocessing.storage;

import io.micronaut.context.annotation.Requires;
import jakarta.inject.Singleton;

/**
 * Checks object storage before the worker consumes jobs.
 */
@Singleton
@Requires(property = "media-processing.worker.enabled", value = "true")
public class ObjectStorageConnectionCheck {

    /**
     * Rejects startup when the configured endpoint or credentials do not work.
     *
     * @param downloader downloader for the provider this worker accepts
     */
    public ObjectStorageConnectionCheck(MinioObjectStorageDownloader downloader) {
        downloader.verifyConnection();
    }
}
