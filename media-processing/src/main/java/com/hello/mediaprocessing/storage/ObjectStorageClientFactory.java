package com.hello.mediaprocessing.storage;

import com.hello.mediaprocessing.config.MediaProcessingStorageProperties;
import io.micronaut.context.annotation.Bean;
import io.micronaut.context.annotation.Factory;
import jakarta.inject.Singleton;
import java.net.URI;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;

/**
 * Builds the S3 client shared by the worker's downloader and uploader.
 */
@Factory
public class ObjectStorageClientFactory {

    /**
     * Creates a client for the configured S3-compatible endpoint.
     *
     * @param storageProperties endpoint, credentials, region and addressing style
     * @return client closed with the application context
     */
    @Singleton
    @Bean(preDestroy = "close")
    S3Client s3Client(MediaProcessingStorageProperties storageProperties) {
        // The settings keep their "minio" names so existing worker env files still apply.
        MediaProcessingStorageProperties.Minio connection = storageProperties.getMinio();
        URI endpoint = requireHttpsEndpointUnlessLocalDevelopment(
                connection.getEndpoint(), storageProperties.isLocalDevelopment());
        return S3Client.builder()
                .endpointOverride(endpoint)
                .region(Region.of(connection.getRegion()))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(connection.getAccessKey(), connection.getSecretKey())))
                .serviceConfiguration(S3Configuration.builder()
                        .pathStyleAccessEnabled(connection.isPathStyleAccess())
                        // Cloudflare R2 does not accept the SDK's chunked streaming signature.
                        .chunkedEncodingEnabled(false)
                        .build())
                .build();
    }

    /**
     * Rejects non-HTTPS endpoints unless local-development HTTP is explicitly allowed.
     *
     * @param endpoint configured storage endpoint
     * @param localDevelopment whether HTTP is permitted for local development
     * @return parsed endpoint
     */
    private static URI requireHttpsEndpointUnlessLocalDevelopment(String endpoint, boolean localDevelopment) {
        URI uri;
        try {
            uri = URI.create(endpoint);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Invalid object storage endpoint: " + endpoint, e);
        }
        String scheme = uri.getScheme();
        if ("https".equalsIgnoreCase(scheme) || (localDevelopment && "http".equalsIgnoreCase(scheme))) {
            return uri;
        }
        throw new IllegalStateException(
                "Object storage endpoint must use HTTPS unless media-processing.storage.local-development is enabled: "
                        + endpoint);
    }
}
