package com.hello.mediaprocessing.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.hello.mediaprocessing.config.MediaProcessingStorageProperties;
import org.junit.jupiter.api.Test;

/**
 * Covers endpoint scheme checks made before the S3 client is constructed.
 */
class ObjectStorageClientFactoryTest {

    private final ObjectStorageClientFactory factory = new ObjectStorageClientFactory();

    /** HTTPS endpoints are accepted without local-development mode. */
    @Test
    void s3Client_httpsEndpoint_isAcceptedWithoutLocalDevelopment() {
        MediaProcessingStorageProperties storageProperties = new MediaProcessingStorageProperties();
        storageProperties.getMinio().setEndpoint("https://storage.example.com");

        assertThatCode(() -> factory.s3Client(storageProperties).close()).doesNotThrowAnyException();
    }

    /** The localhost HTTP default is allowed when local development is enabled. */
    @Test
    void s3Client_localhostHttp_isAcceptedWhenLocalDevelopmentEnabled() {
        MediaProcessingStorageProperties storageProperties = new MediaProcessingStorageProperties();
        storageProperties.setLocalDevelopment(true);

        assertThat(storageProperties.getMinio().getEndpoint()).isEqualTo("http://localhost:9100");
        assertThatCode(() -> factory.s3Client(storageProperties).close()).doesNotThrowAnyException();
    }

    /** HTTP endpoints are rejected in production configuration. */
    @Test
    void s3Client_httpEndpointWithoutLocalDevelopment_failsFast() {
        MediaProcessingStorageProperties storageProperties = new MediaProcessingStorageProperties();
        storageProperties.getMinio().setEndpoint("http://storage.example.com");

        assertThatThrownBy(() -> factory.s3Client(storageProperties))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("HTTPS")
                .hasMessageContaining("http://storage.example.com");
    }
}
