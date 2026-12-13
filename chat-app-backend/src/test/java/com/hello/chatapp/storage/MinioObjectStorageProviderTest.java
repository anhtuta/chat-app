package com.hello.chatapp.storage;

import com.hello.chatapp.config.MediaStorageProperties;
import org.junit.jupiter.api.Test;

/**
 * Verifies MinIO startup work stays inactive when another provider is selected.
 */
class MinioObjectStorageProviderTest {

    /**
     * Verifies bucket initialization does not contact MinIO when S3 is active.
     */
    @Test
    void ensureBucketExists_skipsWhenS3IsActive() {
        MediaStorageProperties properties = new MediaStorageProperties();
        properties.setProvider(ObjectStorageProviderType.S3);
        MinioObjectStorageProvider provider = new MinioObjectStorageProvider(properties);

        provider.ensureBucketExists();
    }
}
