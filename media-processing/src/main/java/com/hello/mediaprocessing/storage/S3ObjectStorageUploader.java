package com.hello.mediaprocessing.storage;

import com.hello.mediaprocessing.config.MediaProcessingStorageProperties;
import com.hello.mediaprocessing.constant.MediaProcessingFailureReason;
import com.hello.mediaprocessing.constant.ObjectStorageProviderType;
import com.hello.mediaprocessing.model.ObjectStorageUploadResult;
import jakarta.inject.Singleton;
import java.nio.file.Files;
import java.nio.file.Path;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

/**
 * Uploads derived objects to an S3-compatible store with AWS SDK v2.
 */
@Singleton
public class S3ObjectStorageUploader implements ObjectStorageUploader {

    private final ObjectStorageProviderType providerType;
    private final S3Client s3Client;

    public S3ObjectStorageUploader(MediaProcessingStorageProperties storageProperties, S3Client s3Client) {
        this.providerType = storageProperties.getProvider();
        this.s3Client = s3Client;
    }

    /**
     * Returns the configured provider, so jobs stamped MINIO or S3 route to this client.
     *
     * @return provider selected by {@code media-processing.storage.provider}
     */
    @Override
    public ObjectStorageProviderType getType() {
        return providerType;
    }

    /**
     * Uploads a local file in a single request and returns the key that was written.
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
            s3Client.putObject(
                    PutObjectRequest.builder()
                            .bucket(bucket)
                            .key(objectKey)
                            .contentType(contentType)
                            .build(),
                    RequestBody.fromFile(sourcePath));
            return new ObjectStorageUploadResult(objectKey, objectSize, contentType);
        } catch (ObjectStorageUploadException e) {
            throw e;
        } catch (Exception e) {
            throw new ObjectStorageUploadException(
                    MediaProcessingFailureReason.TRANSCODE_UPLOAD_FAILED,
                    "Failed to upload derived object to storage: " + bucket + "/" + objectKey,
                    e);
        }
    }
}
