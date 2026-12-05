package com.hello.mediaprocessing.storage;

import com.hello.mediaprocessing.config.MediaProcessingStorageProperties;
import io.micronaut.context.annotation.Context;
import io.micronaut.context.annotation.Requires;

/**
 * Checks object storage before the worker consumes jobs.
 */
@Context
@Requires(property = "media-processing.worker.enabled", value = "true")
public class ObjectStorageConnectionCheck {

    /**
     * Rejects startup when the configured endpoint or credentials do not work.
     *
     * @param downloader downloader for the provider this worker accepts
     * @param storageProperties configuration for the startup probe object
     */
    public ObjectStorageConnectionCheck(
            MinioObjectStorageDownloader downloader, MediaProcessingStorageProperties storageProperties) {
        downloader.verifyConnection(storageProperties.getStartupCheckBucket(), storageProperties.getStartupCheckObjectKey());
    }
}
