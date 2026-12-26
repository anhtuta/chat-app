package com.hello.chatapp.storage;

import com.hello.chatapp.config.MediaStorageProperties;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.AbortMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.BucketLocationConstraint;
import software.amazon.awssdk.services.s3.model.CompleteMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.CompletedMultipartUpload;
import software.amazon.awssdk.services.s3.model.CompletedPart;
import software.amazon.awssdk.services.s3.model.CreateBucketConfiguration;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.CreateMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.UploadPartRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.UploadPartPresignRequest;

import java.io.InputStream;
import java.net.URI;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.OptionalLong;

/**
 * S3-compatible provider implementation backed by AWS SDK v2.
 */
@Component
public class S3ObjectStorageProvider implements ObjectStorageProvider {

    private static final Logger logger = LoggerFactory.getLogger(S3ObjectStorageProvider.class);

    /**
     * Historical application default that must not be used against a real bucket.
     */
    static final String PLACEHOLDER_ACCESS_KEY = "test-access-key";

    /**
     * Historical application default that must not be used against a real bucket.
     */
    static final String PLACEHOLDER_SECRET_KEY = "test-secret-key";

    private final MediaStorageProperties mediaStorageProperties;
    private final MediaStorageProperties.S3 s3;
    private volatile S3Client s3Client;
    private volatile S3Presigner s3Presigner;

    public S3ObjectStorageProvider(MediaStorageProperties mediaStorageProperties) {
        this.mediaStorageProperties = mediaStorageProperties;
        this.s3 = mediaStorageProperties.getS3();
    }

    /**
     * Ensures the configured bucket exists when S3 is the active provider.
     */
    @PostConstruct
    public void ensureBucketExistsWhenActive() {
        if (mediaStorageProperties.getProvider() != ObjectStorageProviderType.S3) {
            return;
        }
        warnIfPresignedEndpointIsInsecure();
        rejectPlaceholderCredentials();

        try {
            s3Client().headBucket(HeadBucketRequest.builder().bucket(s3.getBucket()).build());
        } catch (NoSuchBucketException e) {
            createBucket(s3);
            return;
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                createBucket(s3);
                return;
            }
            throw new IllegalStateException("Failed to verify S3 bucket existence", e);
        } catch (SdkException e) {
            throw new IllegalStateException("Failed to verify S3 bucket existence", e);
        }
    }

    /**
     * Closes the cached S3 client and presigner when the provider shuts down.
     */
    @PreDestroy
    public void close() {
        S3Client client = s3Client;
        if (client != null) {
            client.close();
        }
        S3Presigner presigner = s3Presigner;
        if (presigner != null) {
            presigner.close();
        }
    }

    /**
     * Returns resolved connection metadata for the configured S3-compatible provider.
     *
     * @return storage provider descriptor used by the application
     */
    @Override
    public ObjectStorageProviderDescriptor describe() {
        return new ObjectStorageProviderDescriptor(
                getType(),
                s3.getBucket(),
                s3.getRegion(),
                s3.getEndpoint(),
                s3.isPathStyleAccess(),
                true);
    }

    /**
     * Returns the provider type for AWS S3 and S3-compatible endpoints.
     *
     * @return {@link ObjectStorageProviderType#S3}
     */
    @Override
    public ObjectStorageProviderType getType() {
        return ObjectStorageProviderType.S3;
    }

    /**
     * Builds a presigned single-part upload URL for one object key. The size is part of the signature, so the URL
     * cannot store a larger object. {@code If-None-Match: *} is signed too, so it cannot replace a file that was already
     * uploaded and scanned.
     *
     * @param objectKey destination object key
     * @param sizeBytes exact size of the upload
     * @return presigned PUT URL
     */
    @Override
    public String buildUploadUrl(String objectKey, long sizeBytes) {
        PutObjectRequest request = PutObjectRequest.builder()
                .bucket(s3.getBucket())
                .key(objectKey)
                .contentLength(sizeBytes)
                .overrideConfiguration(override -> override.putHeader("If-None-Match", "*"))
                .build();
        return presigner().presignPutObject(PutObjectPresignRequest.builder()
                        .signatureDuration(Duration.ofMinutes(mediaStorageProperties.getUploadUrlTtlMinutes()))
                        .putObjectRequest(request)
                        .build())
                .url()
                .toString();
    }

    /**
     * Starts one multipart upload and returns the provider upload id.
     *
     * @param objectKey destination object key
     * @return multipart upload id
     */
    @Override
    public String createMultipartUpload(String objectKey) {
        return s3Client().createMultipartUpload(CreateMultipartUploadRequest.builder()
                        .bucket(s3.getBucket())
                        .key(objectKey)
                        .build())
                .uploadId();
    }

    /**
     * Builds a presigned upload-part URL for one multipart part.
     *
     * @param objectKey destination object key
     * @param multipartUploadId provider upload id
     * @param partNumber one-based multipart part number
     * @return presigned upload-part URL
     */
    @Override
    public String buildMultipartUploadPartUrl(String objectKey, String multipartUploadId, int partNumber) {
        UploadPartRequest request = UploadPartRequest.builder()
                .bucket(s3.getBucket())
                .key(objectKey)
                .uploadId(multipartUploadId)
                .partNumber(partNumber)
                .build();
        return presigner().presignUploadPart(UploadPartPresignRequest.builder()
                        .signatureDuration(Duration.ofMinutes(mediaStorageProperties.getUploadUrlTtlMinutes()))
                        .uploadPartRequest(request)
                        .build())
                .url()
                .toString();
    }

    /**
     * Completes a multipart upload using ordered part metadata captured during uploads.
     *
     * @param objectKey destination object key
     * @param multipartUploadId provider upload id
     * @param parts ordered part metadata
     */
    @Override
    public void completeMultipartUpload(
            String objectKey,
            String multipartUploadId,
            List<ObjectStorageCompletedPart> parts) {
        List<CompletedPart> completedParts = parts.stream()
                .sorted(Comparator.comparingInt(ObjectStorageCompletedPart::partNumber))
                .map(part -> CompletedPart.builder()
                        .partNumber(part.partNumber())
                        .eTag(normalizeEtag(part.etag()))
                        .build())
                .toList();
        CompletedMultipartUpload completedUpload = CompletedMultipartUpload.builder()
                .parts(completedParts)
                .build();
        s3Client().completeMultipartUpload(CompleteMultipartUploadRequest.builder()
                .bucket(s3.getBucket())
                .key(objectKey)
                .uploadId(multipartUploadId)
                .multipartUpload(completedUpload)
                .build());
    }

    /**
     * Aborts a multipart upload so uploaded parts are discarded.
     *
     * @param objectKey destination object key
     * @param multipartUploadId provider upload id
     */
    @Override
    public void abortMultipartUpload(String objectKey, String multipartUploadId) {
        s3Client().abortMultipartUpload(AbortMultipartUploadRequest.builder()
                .bucket(s3.getBucket())
                .key(objectKey)
                .uploadId(multipartUploadId)
                .build());
    }

    /**
     * Builds a presigned read URL for one object key.
     *
     * @param objectKey object key to download or stream
     * @return presigned GET URL
     */
    @Override
    public String buildReadUrl(String objectKey) {
        GetObjectRequest request = GetObjectRequest.builder()
                .bucket(s3.getBucket())
                .key(objectKey)
                .build();
        return presigner().presignGetObject(GetObjectPresignRequest.builder()
                        .signatureDuration(Duration.ofMinutes(mediaStorageProperties.getReadUrlTtlMinutes()))
                        .getObjectRequest(request)
                        .build())
                .url()
                .toString();
    }

    /**
     * Returns the stored size of one object in the configured bucket.
     *
     * @param objectKey object key to inspect
     * @return size in bytes, or empty when the object is missing
     */
    @Override
    public OptionalLong getObjectSize(String objectKey) {
        try {
            return OptionalLong.of(s3Client().headObject(HeadObjectRequest.builder()
                            .bucket(s3.getBucket())
                            .key(objectKey)
                            .build())
                    .contentLength());
        } catch (NoSuchKeyException e) {
            return OptionalLong.empty();
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                return OptionalLong.empty();
            }
            throw new IllegalStateException("Failed to read object metadata from S3", e);
        }
    }

    /**
     * Opens one object of the configured bucket for reading.
     *
     * @param objectKey object key to read
     * @return the object's content
     */
    @Override
    public InputStream openObject(String objectKey) {
        return s3Client().getObject(GetObjectRequest.builder()
                .bucket(s3.getBucket())
                .key(objectKey)
                .build());
    }

    /**
     * Deletes one object from the configured bucket.
     *
     * @param objectKey object key that should be removed
     */
    @Override
    public void deleteObject(String objectKey) {
        s3Client().deleteObject(DeleteObjectRequest.builder()
                .bucket(s3.getBucket())
                .key(objectKey)
                .build());
    }

    /**
     * Creates the configured bucket after a missing-bucket check when S3 is active.
     *
     * @param s3 resolved S3 configuration
     */
    private void createBucket(MediaStorageProperties.S3 s3) {
        try {
            CreateBucketRequest.Builder request = CreateBucketRequest.builder()
                    .bucket(s3.getBucket());
            if ((s3.getEndpoint() == null || s3.getEndpoint().isBlank()) && !"us-east-1".equals(s3.getRegion())) {
                request.createBucketConfiguration(CreateBucketConfiguration.builder()
                        .locationConstraint(BucketLocationConstraint.fromValue(s3.getRegion()))
                        .build());
            }
            s3Client().createBucket(request.build());
            logger.info("Created S3 bucket {}", s3.getBucket());
        } catch (S3Exception e) {
            String errorCode = e.awsErrorDetails() == null ? null : e.awsErrorDetails().errorCode();
            if ("BucketAlreadyOwnedByYou".equals(errorCode) || "BucketAlreadyExists".equals(errorCode)) {
                return;
            }
            throw new IllegalStateException("Failed to create S3 bucket", e);
        }
    }

    /**
     * Returns the shared S3 client, creating it on the first S3 operation.
     *
     * @return cached S3 client
     */
    private S3Client s3Client() {
        S3Client existing = s3Client;
        if (existing != null) {
            return existing;
        }
        synchronized (this) {
            if (s3Client == null) {
                s3Client = buildS3Client();
            }
            return s3Client;
        }
    }

    /**
     * Builds a synchronous S3 client using the configured endpoint, region, credentials, and path style.
     *
     * @return configured S3 client
     */
    private S3Client buildS3Client() {
        var builder = S3Client.builder()
                .region(resolveRegion())
                .credentialsProvider(resolveCredentialsProvider())
                .serviceConfiguration(resolveS3Configuration());
        URI endpoint = resolveEndpointOverride();
        if (endpoint != null) {
            builder.endpointOverride(endpoint);
        }
        return builder.build();
    }

    /**
     * Returns the shared S3 presigner, creating it on the first presign call.
     *
     * @return cached S3 presigner
     */
    private S3Presigner presigner() {
        S3Presigner existing = s3Presigner;
        if (existing != null) {
            return existing;
        }
        synchronized (this) {
            if (s3Presigner == null) {
                s3Presigner = buildPresigner();
            }
            return s3Presigner;
        }
    }

    /**
     * Builds an S3 presigner using the public endpoint when configured.
     *
     * @return configured S3 presigner
     */
    private S3Presigner buildPresigner() {
        var builder = S3Presigner.builder()
                .region(resolveRegion())
                .credentialsProvider(resolveCredentialsProvider())
                .serviceConfiguration(resolveS3Configuration());
        String publicEndpoint = s3.getPublicEndpoint();
        URI endpoint = publicEndpoint == null || publicEndpoint.isEmpty()
                ? resolveEndpointOverride()
                : parseEndpoint(publicEndpoint);
        if (endpoint != null) {
            builder.endpointOverride(endpoint);
        }
        return builder.build();
    }

    /**
     * Returns the configured S3 region.
     *
     * @return AWS SDK region object
     */
    private Region resolveRegion() {
        return Region.of(s3.getRegion());
    }

    /**
     * Returns static credentials when both keys are set, otherwise the AWS default chain.
     *
     * @return credential provider for the S3 client and presigner
     */
    private AwsCredentialsProvider resolveCredentialsProvider() {
        String accessKey = s3.getAccessKey();
        String secretKey = s3.getSecretKey();
        boolean hasAccessKey = accessKey != null && !accessKey.isBlank();
        boolean hasSecretKey = secretKey != null && !secretKey.isBlank();
        if (hasAccessKey && hasSecretKey) {
            return StaticCredentialsProvider.create(AwsBasicCredentials.create(accessKey, secretKey));
        }
        if (hasAccessKey || hasSecretKey) {
            throw new IllegalStateException(
                    "S3 access key and secret key must both be set, or both be omitted to use the AWS default credential chain");
        }
        return DefaultCredentialsProvider.create();
    }

    /**
     * Returns the endpoint override when the configuration targets a custom S3-compatible service.
     *
     * @return custom endpoint URI or {@code null} for the AWS default endpoint resolution
     */
    private URI resolveEndpointOverride() {
        String endpoint = s3.getEndpoint();
        if (endpoint == null || endpoint.isEmpty()) {
            return null;
        }
        return parseEndpoint(endpoint);
    }

    /**
     * Rejects the built-in placeholder keys so an unset production config fails before calling S3.
     */
    private void rejectPlaceholderCredentials() {
        if (PLACEHOLDER_ACCESS_KEY.equals(s3.getAccessKey()) || PLACEHOLDER_SECRET_KEY.equals(s3.getSecretKey())) {
            throw new IllegalStateException(
                    "S3 credentials still use placeholder defaults. Set CHAT_MEDIA_S3_ACCESS_KEY and "
                            + "CHAT_MEDIA_S3_SECRET_KEY, or leave both blank to use the AWS default credential chain.");
        }
    }

    /**
     * Warns when browser presigned URLs would be served over HTTP.
     */
    private void warnIfPresignedEndpointIsInsecure() {
        String publicEndpoint = s3.getPublicEndpoint();
        String presignEndpoint = publicEndpoint == null || publicEndpoint.isBlank()
                ? s3.getEndpoint()
                : publicEndpoint;
        if (presignEndpoint == null || presignEndpoint.isBlank()) {
            return;
        }
        if ("http".equalsIgnoreCase(parseEndpoint(presignEndpoint).getScheme())) {
            logger.warn(
                    "S3 presigned URLs use HTTP ({}). Use an HTTPS public endpoint outside local development.",
                    presignEndpoint);
        }
    }

    /**
     * Parses one configured S3 endpoint and requires an absolute URL with a scheme and host.
     *
     * @param endpoint configured endpoint
     * @return parsed endpoint URI
     */
    private URI parseEndpoint(String endpoint) {
        URI uri;
        try {
            uri = URI.create(endpoint);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Invalid S3 endpoint: " + endpoint, e);
        }
        if (endpoint.isBlank() || uri.getScheme() == null || uri.getScheme().isBlank()
                || uri.getHost() == null || uri.getHost().isBlank()) {
            throw new IllegalStateException("Invalid S3 endpoint: " + endpoint);
        }
        return uri;
    }

    /**
     * Returns the S3-specific client configuration, including path-style access when required.
     *
     * @return configured AWS SDK S3 settings
     */
    private S3Configuration resolveS3Configuration() {
        return S3Configuration.builder()
                .pathStyleAccessEnabled(s3.isPathStyleAccess())
                .build();
    }

    /**
     * Removes surrounding double quotes from one multipart ETag when callers captured the raw header value.
     *
     * @param etag raw provider ETag value
     * @return normalized ETag without surrounding quotes
     */
    private String normalizeEtag(String etag) {
        if (etag == null) {
            return null;
        }
        if (etag.length() >= 2 && etag.startsWith("\"") && etag.endsWith("\"")) {
            return etag.substring(1, etag.length() - 1);
        }
        return etag;
    }
}
