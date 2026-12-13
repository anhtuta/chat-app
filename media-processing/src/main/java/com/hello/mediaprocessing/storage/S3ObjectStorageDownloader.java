package com.hello.mediaprocessing.storage;

import com.hello.mediaprocessing.config.MediaProcessingStorageProperties;
import com.hello.mediaprocessing.constant.MediaProcessingFailureReason;
import com.hello.mediaprocessing.constant.ObjectStorageProviderType;
import com.hello.mediaprocessing.model.ObjectStorageDownloadResult;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.S3Exception;

/**
 * Downloads source objects from an S3-compatible store with AWS SDK v2.
 */
@Singleton
public class S3ObjectStorageDownloader implements ObjectStorageDownloader {

    private final ObjectStorageProviderType providerType;
    private final String endpoint;
    private final S3Client s3Client;

    public S3ObjectStorageDownloader(MediaProcessingStorageProperties storageProperties, S3Client s3Client) {
        this.providerType = storageProperties.getProvider();
        this.endpoint = storageProperties.getMinio().getEndpoint();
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
     * Checks read access using the same object metadata operation as a job download.
     *
     * @param bucket bucket containing the provisioned startup probe object
     * @param objectKey key of the provisioned startup probe object
     */
    public void verifyConnection(String bucket, String objectKey) {
        try {
            headObject(bucket, objectKey);
        } catch (Exception e) {
            throw new IllegalStateException(
                    "Cannot read startup probe " + bucket + "/" + objectKey + " at " + endpoint
                            + ". Check the storage endpoint, credentials, and probe object in "
                            + "docs/records/tasks/43_OBJECT_STORAGE_REPLACEMENT.md.",
                    e);
        }
    }

    /**
     * Downloads an object to a local file and returns metadata captured from the storage response.
     *
     * @param bucket bucket that contains the source object
     * @param objectKey object key to download
     * @param targetPath local destination path for the downloaded bytes
     * @return storage metadata for the downloaded object
     */
    @Override
    public ObjectStorageDownloadResult download(String bucket, String objectKey, Path targetPath) {
        try {
            HeadObjectResponse head = headObject(bucket, objectKey);

            long bytesCopied;
            try (InputStream inputStream = s3Client.getObject(
                    GetObjectRequest.builder().bucket(bucket).key(objectKey).build())) {
                bytesCopied = Files.copy(inputStream, targetPath, StandardCopyOption.REPLACE_EXISTING);
            }
            if (bytesCopied <= 0) {
                // TODO: Replace the zero-byte corruption heuristic with decoder-level validation once Phase 4 metadata extraction is in place.
                throw new ObjectStorageDownloadException(
                        MediaProcessingFailureReason.SOURCE_CORRUPTED,
                        "Downloaded source object is empty: " + bucket + "/" + objectKey);
            }

            return new ObjectStorageDownloadResult(bytesCopied, head.contentType(), unquote(head.eTag()));
        } catch (ObjectStorageDownloadException e) {
            throw e;
        } catch (NoSuchKeyException | NoSuchBucketException e) {
            throw sourceMissing(bucket, objectKey, e);
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                throw sourceMissing(bucket, objectKey, e);
            }
            throw new ObjectStorageDownloadException(
                    MediaProcessingFailureReason.SOURCE_UNREADABLE,
                    "Failed to read source object from storage: " + bucket + "/" + objectKey,
                    e);
        } catch (IOException e) {
            throw new ObjectStorageDownloadException(
                    MediaProcessingFailureReason.SOURCE_UNREADABLE,
                    "Failed to download source object from storage: " + bucket + "/" + objectKey,
                    e);
        } catch (Exception e) {
            throw new ObjectStorageDownloadException(
                    MediaProcessingFailureReason.SOURCE_UNREADABLE,
                    "Unexpected storage download failure for " + bucket + "/" + objectKey,
                    e);
        }
    }

    /** Reads object metadata without transferring its content. */
    private HeadObjectResponse headObject(String bucket, String objectKey) {
        return s3Client.headObject(HeadObjectRequest.builder().bucket(bucket).key(objectKey).build());
    }

    /** Builds the failure reported when the bucket or object does not exist. */
    private static ObjectStorageDownloadException sourceMissing(String bucket, String objectKey, Exception cause) {
        return new ObjectStorageDownloadException(
                MediaProcessingFailureReason.SOURCE_MISSING,
                "Source object was not found: " + bucket + "/" + objectKey,
                cause);
    }

    /** Strips the quotes S3 puts around ETag values. */
    private static String unquote(String etag) {
        return etag == null ? null : etag.replace("\"", "");
    }
}
