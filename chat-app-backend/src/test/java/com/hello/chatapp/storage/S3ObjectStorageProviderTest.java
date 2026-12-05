package com.hello.chatapp.storage;

import com.hello.chatapp.config.MediaStorageProperties;
import org.junit.jupiter.api.Test;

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
        MediaStorageProperties properties = new MediaStorageProperties();
        properties.getS3().setEndpoint("http://rustfs:9000");
        properties.getS3().setPublicEndpoint("http://localhost:9000");
        properties.getS3().setPathStyleAccess(true);
        S3ObjectStorageProvider provider = new S3ObjectStorageProvider(properties);

        URI uploadUrl = URI.create(provider.buildUploadUrl("file.txt"));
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
        MediaStorageProperties properties = new MediaStorageProperties();
        properties.getS3().setEndpoint("http://rustfs:9000");
        properties.getS3().setPathStyleAccess(true);
        S3ObjectStorageProvider provider = new S3ObjectStorageProvider(properties);

        assertThat(URI.create(provider.buildUploadUrl("file.txt")).getHost()).isEqualTo("rustfs");
        properties.getS3().setPublicEndpoint(" ");
        assertThat(URI.create(provider.buildReadUrl("file.txt")).getHost()).isEqualTo("rustfs");
    }

    /**
     * Verifies a malformed public endpoint fails with the configured value.
     */
    @Test
    void presignedUrls_rejectMalformedPublicEndpoint() {
        MediaStorageProperties properties = new MediaStorageProperties();
        properties.getS3().setEndpoint("http://rustfs:9000");
        properties.getS3().setPublicEndpoint("http://[");
        S3ObjectStorageProvider provider = new S3ObjectStorageProvider(properties);

        assertThatThrownBy(() -> provider.buildUploadUrl("file.txt"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Invalid S3 endpoint: http://[");
    }
}
