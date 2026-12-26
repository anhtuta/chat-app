package com.hello.mediaprocessing.storage;

import com.hello.mediaprocessing.config.MediaProcessingStorageProperties;
import com.hello.mediaprocessing.constant.MediaProcessingFailureReason;
import com.hello.mediaprocessing.constant.ObjectStorageProviderType;
import com.hello.mediaprocessing.model.ObjectStorageDownloadResult;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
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
    private final long maxSourceBytes;
    private final S3Client s3Client;

    public S3ObjectStorageDownloader(MediaProcessingStorageProperties storageProperties, S3Client s3Client) {
        this.providerType = storageProperties.getProvider();
        this.endpoint = storageProperties.getMinio().getEndpoint();
        this.maxSourceBytes = storageProperties.getMaxSourceBytes();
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
     * An object above {@code media-processing.storage.max-source-bytes} is refused.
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

            if (head.contentLength() != null && head.contentLength() > maxSourceBytes) {
                throw sourceTooLarge(bucket, objectKey);
            }

            long bytesCopied;
            try (ResponseInputStream<GetObjectResponse> inputStream = s3Client.getObject(
                    GetObjectRequest.builder().bucket(bucket).key(objectKey).build())) {
                bytesCopied = copyWithinLimit(inputStream, targetPath);
                if (bytesCopied > maxSourceBytes) {
                    // Closing alone would first read the rest of the object.
                    inputStream.abort();
                    throw sourceTooLarge(bucket, objectKey);
                }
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

    /**
     * Copies the stream to disk, stopping after the first byte above the limit. The object can be replaced after its
     * metadata was read, so the metadata check alone is not enough.
     *
     * @return bytes written, which is more than the limit only when the object is too large
     */
    private long copyWithinLimit(InputStream inputStream, Path targetPath) throws IOException {
        try (OutputStream outputStream = Files.newOutputStream(targetPath)) {
            byte[] buffer = new byte[64 * 1024];
            long copied = 0;
            while (copied <= maxSourceBytes) {
                int read = inputStream.read(buffer, 0, (int) Math.min(buffer.length, maxSourceBytes + 1 - copied));
                if (read < 0) {
                    break;
                }
                outputStream.write(buffer, 0, read);
                copied += read;
            }
            return copied;
        }
    }

    /** Builds the failure reported when the object is above the configured limit. */
    private ObjectStorageDownloadException sourceTooLarge(String bucket, String objectKey) {
        return new ObjectStorageDownloadException(
                MediaProcessingFailureReason.SOURCE_TOO_LARGE,
                "Source object is larger than " + maxSourceBytes + " bytes: " + bucket + "/" + objectKey);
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
