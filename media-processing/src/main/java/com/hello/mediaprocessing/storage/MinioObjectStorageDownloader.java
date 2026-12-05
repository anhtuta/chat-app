package com.hello.mediaprocessing.storage;

import com.hello.mediaprocessing.config.MediaProcessingStorageProperties;
import com.hello.mediaprocessing.constant.MediaProcessingFailureReason;
import com.hello.mediaprocessing.constant.ObjectStorageProviderType;
import com.hello.mediaprocessing.model.ObjectStorageDownloadResult;
import io.minio.GetObjectArgs;
import io.minio.MinioClient;
import io.minio.StatObjectArgs;
import io.minio.StatObjectResponse;
import io.minio.errors.ErrorResponseException;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Downloads source objects with the MinIO SDK, which also speaks to S3-compatible stores such as RustFS.
 */
@Singleton
public class MinioObjectStorageDownloader implements ObjectStorageDownloader {

    private final ObjectStorageProviderType providerType;
    private final String endpoint;
    private final MinioClient minioClient;

    public MinioObjectStorageDownloader(MediaProcessingStorageProperties storageProperties) {
        this.providerType = storageProperties.getProvider();
        MediaProcessingStorageProperties.Minio minio = storageProperties.getMinio();
        this.endpoint = minio.getEndpoint();
        MinioClient minioClient = MinioClient.builder()
                .endpoint(minio.getEndpoint())
                .credentials(minio.getAccessKey(), minio.getSecretKey())
                .region(minio.getRegion())
                .build();
        if (minio.isPathStyleAccess()) {
            minioClient.disableVirtualStyleEndpoint();
        }
        this.minioClient = minioClient;
    }

    /**
     * Returns the configured provider so S3 jobs route to this S3-compatible client.
     *
     * @return provider selected by {@code media-processing.storage.provider}
     */
    @Override
    public ObjectStorageProviderType getType() {
        return providerType;
    }

    /**
     * Checks read access using the same object metadata operation as a job download.
     *
     * @param bucket bucket containing the provisioned startup probe object
     * @param objectKey key of the provisioned startup probe object
     */
    public void verifyConnection(String bucket, String objectKey) {
        try {
            minioClient.statObject(StatObjectArgs.builder().bucket(bucket).object(objectKey).build());
        } catch (Exception e) {
            throw new IllegalStateException(
                    "Cannot read startup probe " + bucket + "/" + objectKey + " at " + endpoint
                            + ". Check the storage endpoint, credentials, and probe object in "
                            + "docs/43_OBJECT_STORAGE_REPLACEMENT.md.",
                    e);
        }
    }

    /**
     * Downloads a MinIO object to a local file and returns metadata captured from the storage response.
     *
     * @param bucket bucket that contains the source object
     * @param objectKey object key to download
     * @param targetPath local destination path for the downloaded bytes
     * @return storage metadata for the downloaded object
     */
    @Override
    public ObjectStorageDownloadResult download(String bucket, String objectKey, Path targetPath) {
        try {
            StatObjectResponse stat = minioClient.statObject(StatObjectArgs.builder()
                    .bucket(bucket)
                    .object(objectKey)
                    .build());

            long bytesCopied;
            try (InputStream inputStream = minioClient.getObject(GetObjectArgs.builder()
                    .bucket(bucket)
                    .object(objectKey)
                    .build())) {
                bytesCopied = Files.copy(inputStream, targetPath, StandardCopyOption.REPLACE_EXISTING);
            }
            if (bytesCopied <= 0) {
                // TODO: Replace the zero-byte corruption heuristic with decoder-level validation once Phase 4 metadata extraction is in place.
                throw new ObjectStorageDownloadException(
                        MediaProcessingFailureReason.SOURCE_CORRUPTED,
                        "Downloaded source object is empty: " + bucket + "/" + objectKey);
            }

            return new ObjectStorageDownloadResult(bytesCopied, stat.contentType(), stat.etag());
        } catch (ErrorResponseException e) {
            String code = e.errorResponse() == null ? null : e.errorResponse().code();
            if ("NoSuchKey".equals(code) || "NoSuchObject".equals(code) || "NoSuchBucket".equals(code)) {
                throw new ObjectStorageDownloadException(
                        MediaProcessingFailureReason.SOURCE_MISSING,
                        "Source object was not found: " + bucket + "/" + objectKey,
                        e);
            }
            throw new ObjectStorageDownloadException(
                    MediaProcessingFailureReason.SOURCE_UNREADABLE,
                    "Failed to read source object from MinIO: " + bucket + "/" + objectKey,
                    e);
        } catch (IOException e) {
            throw new ObjectStorageDownloadException(
                    MediaProcessingFailureReason.SOURCE_UNREADABLE,
                    "Failed to download source object from MinIO: " + bucket + "/" + objectKey,
                    e);
        } catch (Exception e) {
            throw new ObjectStorageDownloadException(
                    MediaProcessingFailureReason.SOURCE_UNREADABLE,
                    "Unexpected MinIO download failure for " + bucket + "/" + objectKey,
                    e);
        }
    }
}
