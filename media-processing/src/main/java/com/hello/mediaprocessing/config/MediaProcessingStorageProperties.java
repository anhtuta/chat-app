package com.hello.mediaprocessing.config;

import com.hello.mediaprocessing.constant.ObjectStorageProviderType;
import io.micronaut.context.annotation.ConfigurationProperties;
import io.micronaut.core.annotation.Introspected;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

/**
 * Binds object-storage settings used when workers download media source files.
 */
@ConfigurationProperties("media-processing.storage")
@Introspected
@Getter
@Setter
public class MediaProcessingStorageProperties {

    /**
     * Provider stamped on jobs this worker accepts. Local RustFS uses {@code S3}.
     */
    @NotNull
    private ObjectStorageProviderType provider = ObjectStorageProviderType.S3;

    @NotBlank
    private String startupCheckBucket = "chat-media";

    @NotBlank
    private String startupCheckObjectKey = "_health/media-processing";

    /**
     * When true, HTTP MinIO endpoints are allowed. Production must leave this false and use HTTPS.
     */
    private boolean localDevelopment = false;

    @Valid
    @NotNull
    private Minio minio = new Minio();

    /**
     * Holds the service credentials and connection details for direct MinIO access.
     */
    @ConfigurationProperties("minio")
    @Introspected
    @Getter
    @Setter
    public static class Minio {
        @NotBlank
        private String endpoint = "http://localhost:9000";

        @NotBlank
        private String accessKey = "rustfslocal";

        @NotBlank
        private String secretKey = "rustfslocalsecret";

        @NotBlank
        private String region = "us-east-1";

        private boolean pathStyleAccess = true;
    }
}
