package com.hello.mediaprocessing.storage;

import com.hello.mediaprocessing.config.MediaProcessingStorageProperties;
import com.hello.mediaprocessing.constant.MediaProcessingFailureReason;
import com.hello.mediaprocessing.constant.ObjectStorageProviderType;
import com.hello.mediaprocessing.model.ObjectStorageUploadResult;
import io.minio.MinioClient;
import io.minio.ObjectWriteResponse;
import io.minio.PutObjectArgs;
import jakarta.inject.Singleton;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Uploads derived objects with the MinIO SDK, which also speaks to S3-compatible stores such as RustFS.
 */
@Singleton
public class MinioObjectStorageUploader implements ObjectStorageUploader {

    private final ObjectStorageProviderType providerType;
    private final MinioClient minioClient;

    public MinioObjectStorageUploader(MediaProcessingStorageProperties storageProperties) {
        this.providerType = storageProperties.getProvider();
        MediaProcessingStorageProperties.Minio minio = storageProperties.getMinio();
        requireHttpsEndpointUnlessLocalDevelopment(minio.getEndpoint(), storageProperties.isLocalDevelopment());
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
     * Uploads a local file into MinIO and returns the key that was written.
     *
     * @param bucket destination bucket
     * @param objectKey destination object key
     * @param sourcePath local file to upload
     * @param contentType content type stored with the object
     * @return upload metadata
     */
    @Override
    public ObjectStorageUploadResult upload(String bucket, String objectKey, Path sourcePath, String contentType) {
        try {
            long objectSize = Files.size(sourcePath);
            if (objectSize <= 0) {
                throw new ObjectStorageUploadException(
                        MediaProcessingFailureReason.TRANSCODE_UPLOAD_FAILED,
                        "Refusing to upload empty derived object: " + bucket + "/" + objectKey);
            }
            try (InputStream inputStream = Files.newInputStream(sourcePath)) {
                ObjectWriteResponse response = minioClient.putObject(PutObjectArgs.builder()
                        .bucket(bucket)
                        .object(objectKey)
                        .contentType(contentType)
                        .stream(inputStream, objectSize, -1L)
                        .build());
                if (response == null) {
                    throw new ObjectStorageUploadException(
                            MediaProcessingFailureReason.TRANSCODE_UPLOAD_FAILED,
                            "MinIO returned no response while uploading " + bucket + "/" + objectKey);
                }
            }
            return new ObjectStorageUploadResult(objectKey, objectSize, contentType);
        } catch (ObjectStorageUploadException e) {
            throw e;
        } catch (Exception e) {
            throw new ObjectStorageUploadException(
                    MediaProcessingFailureReason.TRANSCODE_UPLOAD_FAILED,
                    "Failed to upload derived object to MinIO: " + bucket + "/" + objectKey,
                    e);
        }
    }

    /**
     * Rejects non-HTTPS MinIO endpoints unless local-development HTTP is explicitly allowed.
     *
     * @param endpoint configured MinIO endpoint
     * @param localDevelopment whether HTTP is permitted for local development
     */
    private static void requireHttpsEndpointUnlessLocalDevelopment(String endpoint, boolean localDevelopment) {
        URI uri;
        try {
            uri = URI.create(endpoint);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Invalid MinIO endpoint: " + endpoint, e);
        }
        String scheme = uri.getScheme();
        if (scheme != null && scheme.equalsIgnoreCase("https")) {
            return;
        }
        if (localDevelopment && scheme != null && scheme.equalsIgnoreCase("http")) {
            return;
        }
        throw new IllegalStateException(
                "MinIO endpoint must use HTTPS unless media-processing.storage.local-development is enabled: "
                        + endpoint);
    }
}
