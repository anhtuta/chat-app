package com.hello.chatapp.storage;

import java.io.InputStream;
import java.util.OptionalLong;
/**
 * Strategy interface for one object-storage provider implementation.
 * Used by media upload sessions to create presigned URLs and manage multipart uploads
 * without coupling callers to MinIO/S3 client APIs.
 */
public interface ObjectStorageProvider {

    /**
     * Returns static connection metadata for this provider (type, bucket, region, endpoint, path-style).
     */
    ObjectStorageProviderDescriptor describe();

    /**
     * Returns the provider type used for registry lookup and persistence on {@code media_uploads}.
     */
    ObjectStorageProviderType getType();

    /**
     * Builds a time-limited presigned PUT URL for a single-part object upload to {@code objectKey}.
     *
     * @param objectKey destination object key in the provider bucket
     * @param sizeBytes size the client declared; the S3 provider signs it, so storage refuses any other size.
     *        That URL also stores a file only once, and the client must send {@code If-None-Match: *} with it.
     * @return URL the client can PUT the full object bytes to
     */
    String buildUploadUrl(String objectKey, long sizeBytes);

    /**
     * Starts a multipart upload for {@code objectKey} and returns the provider upload id.
     * Callers should persist that id and pass it to later part-url / complete / abort calls.
     *
     * @param objectKey destination object key in the provider bucket
     * @return provider multipart upload id
     */
    String createMultipartUpload(String objectKey);

    /**
     * Builds a time-limited presigned PUT URL for one multipart part.
     * The URL embeds {@code multipartUploadId} and {@code partNumber} (SigV4 for MinIO/S3).
     *
     * @param objectKey destination object key in the provider bucket
     * @param multipartUploadId id returned by {@link #createMultipartUpload(String)}
     * @param partNumber 1-based part number
     * @return URL the client can PUT that part's bytes to
     */
    String buildMultipartUploadPartUrl(String objectKey, String multipartUploadId, int partNumber);

    /**
     * Assembles previously uploaded parts into the final object under {@code objectKey}.
     *
     * @param objectKey destination object key in the provider bucket
     * @param multipartUploadId id returned by {@link #createMultipartUpload(String)}
     * @param parts ordered part number + ETag pairs from successful part PUTs
     */
    void completeMultipartUpload(String objectKey, String multipartUploadId, java.util.List<ObjectStorageCompletedPart> parts);

    /**
     * Cancels an in-progress multipart upload and discards any uploaded parts for that upload id.
     *
     * @param objectKey destination object key in the provider bucket
     * @param multipartUploadId id returned by {@link #createMultipartUpload(String)}
     */
    void abortMultipartUpload(String objectKey, String multipartUploadId);

    /**
     * Builds a time-limited presigned GET URL for reading {@code objectKey}.
     *
     * @param objectKey object key in the provider bucket
     * @return URL clients can use to download or stream the object
     */
    String buildReadUrl(String objectKey);

    /**
     * Returns the size of the stored object, as reported by the storage and not by the client.
     *
     * @param objectKey object key in the provider bucket
     * @return size in bytes, or empty if the object is missing
     */
    OptionalLong getObjectSize(String objectKey);

    /**
     * Opens the stored object for reading. The caller closes the stream.
     *
     * @param objectKey object key in the provider bucket
     * @return the object's content
     */
    InputStream openObject(String objectKey);

    /**
     * Returns whether an object currently exists at {@code objectKey}.
     *
     * @param objectKey object key in the provider bucket
     * @return {@code true} if the object exists; {@code false} if missing
     */
    default boolean objectExists(String objectKey) {
        return getObjectSize(objectKey).isPresent();
    }

    /**
     * Deletes an object that is no longer referenced by a media row.
     *
     * @param objectKey object key to remove
     */
    void deleteObject(String objectKey);
}
