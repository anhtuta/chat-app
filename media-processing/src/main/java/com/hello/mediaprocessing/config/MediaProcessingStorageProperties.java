package com.hello.mediaprocessing.config;

import com.hello.mediaprocessing.constant.ObjectStorageProviderType;
import io.micronaut.context.annotation.ConfigurationProperties;
import io.micronaut.core.annotation.Introspected;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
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
     * Provider stamped on jobs this worker accepts. Keep MinIO until existing jobs drain before opting into S3.
     */
    @NotNull
    private ObjectStorageProviderType provider = ObjectStorageProviderType.MINIO;

    @NotBlank
    private String startupCheckBucket = "chat-media";

    @NotBlank
    private String startupCheckObjectKey = "_health/media-processing";

    /**
     * When true, HTTP MinIO endpoints are allowed. Production must leave this false and use HTTPS.
     */
    private boolean localDevelopment = false;

    /**
     * Largest source object the worker downloads. Keep it at least as large as the backend's biggest image or
     * video limit ({@code chat.media.max-size}), or valid uploads fail.
     */
    @Min(1)
    private long maxSourceBytes = 200L * 1024 * 1024;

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
        private String endpoint = "http://localhost:9100";

        @NotBlank
        private String accessKey = "minioadmin";

        @NotBlank
        private String secretKey = "minioadmin";

        @NotBlank
        private String region = "us-east-1";

        private boolean pathStyleAccess = true;
    }
}
