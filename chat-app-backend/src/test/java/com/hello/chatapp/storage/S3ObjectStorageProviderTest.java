package com.hello.chatapp.storage;

import com.hello.chatapp.config.MediaStorageProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.URI;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Verifies S3 presigned URL endpoint selection without a storage server.
 */
class S3ObjectStorageProviderTest {

    /**
     * Verifies presigned URLs use the browser endpoint, path-style key, and SigV4 query.
     */
    @Test
    void presignedUrls_usePublicEndpoint() {
        MediaStorageProperties properties = configuredProperties();
        properties.getS3().setEndpoint("http://rustfs:9000");
        properties.getS3().setPublicEndpoint("http://localhost:9000");
        properties.getS3().setPathStyleAccess(true);
        S3ObjectStorageProvider provider = new S3ObjectStorageProvider(properties);

        URI uploadUrl = URI.create(provider.buildUploadUrl("file.txt", 4));
        assertThat(uploadUrl.getHost()).isEqualTo("localhost");
        assertThat(uploadUrl.getPath()).startsWith("/chat-media/");
        assertThat(uploadUrl.getQuery()).contains("X-Amz-Signature=");
        assertThat(uploadUrl.getQuery()).contains("X-Amz-Algorithm=AWS4-HMAC-SHA256");
        assertThat(URI.create(provider.buildReadUrl("file.txt")).getHost()).isEqualTo("localhost");
        assertThat(URI.create(provider.buildMultipartUploadPartUrl("file.txt", "upload-id", 1)).getHost())
                .isEqualTo("localhost");
    }

    /**
     * Verifies an unset public endpoint preserves the existing endpoint behavior.
     */
    @Test
    void presignedUrls_fallBackToInternalEndpoint() {
        MediaStorageProperties properties = configuredProperties();
        properties.getS3().setEndpoint("http://rustfs:9000");
        properties.getS3().setPathStyleAccess(true);
        S3ObjectStorageProvider provider = new S3ObjectStorageProvider(properties);

        assertThat(URI.create(provider.buildUploadUrl("file.txt", 4)).getHost()).isEqualTo("rustfs");
        properties.getS3().setPublicEndpoint("");
        assertThat(URI.create(provider.buildReadUrl("file.txt")).getHost()).isEqualTo("rustfs");
    }

    /**
     * Verifies blank, relative, and scheme-only public endpoints fail with the configured value.
     *
     * @param publicEndpoint endpoint value that should be rejected
     */
    @ParameterizedTest
    @ValueSource(strings = {" ", "http:", "http://", "not-a-url", "http://["})
    void presignedUrls_rejectMalformedPublicEndpoint(String publicEndpoint) {
        MediaStorageProperties properties = configuredProperties();
        properties.getS3().setEndpoint("http://rustfs:9000");
        properties.getS3().setPublicEndpoint(publicEndpoint);
        S3ObjectStorageProvider provider = new S3ObjectStorageProvider(properties);

        assertThatThrownBy(() -> provider.buildUploadUrl("file.txt", 4))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Invalid S3 endpoint: " + publicEndpoint);
    }

    /**
     * Verifies placeholder credentials fail before the provider contacts storage.
     */
    @Test
    void ensureBucketExistsWhenActive_rejectsPlaceholderCredentials() {
        MediaStorageProperties properties = configuredProperties();
        properties.setProvider(ObjectStorageProviderType.S3);
        properties.getS3().setAccessKey(S3ObjectStorageProvider.PLACEHOLDER_ACCESS_KEY);
        properties.getS3().setSecretKey(S3ObjectStorageProvider.PLACEHOLDER_SECRET_KEY);
        S3ObjectStorageProvider provider = new S3ObjectStorageProvider(properties);

        assertThatThrownBy(provider::ensureBucketExistsWhenActive)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("placeholder");
    }

    /**
     * Returns S3 settings with explicit non-placeholder credentials.
     *
     * @return properties ready for presign checks
     */
    private static MediaStorageProperties configuredProperties() {
        MediaStorageProperties properties = new MediaStorageProperties();
        properties.getS3().setAccessKey("example-access-key");
        properties.getS3().setSecretKey("example-secret-key");
        return properties;
    }
}
