package com.hello.mediaprocessing.service;

import com.hello.mediaprocessing.config.MediaProcessingImageDerivativeProperties;
import com.hello.mediaprocessing.constant.MediaProcessingFailureReason;
import com.hello.mediaprocessing.constant.ProcessingTarget;
import com.hello.mediaprocessing.exception.ImageProcessingException;
import com.hello.mediaprocessing.model.ImageDerivativeOutcome;
import com.hello.mediaprocessing.model.ImageMetadata;
import com.hello.mediaprocessing.model.MediaProcessingJobMessage;
import com.hello.mediaprocessing.storage.ObjectStorageUploadException;
import com.hello.mediaprocessing.storage.ObjectStorageUploaderRegistry;
import com.hello.mediaprocessing.util.ImageDerivativeObjectKeys;
import jakarta.inject.Singleton;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Probes an image and uploads its thumbnail and preview JPEGs. The original upload is never changed.
 */
@Singleton
public class ImageDerivativeProcessor {

    private static final Logger logger = LoggerFactory.getLogger(ImageDerivativeProcessor.class);

    /**
     * Codecs that get derivatives. GIF would lose its animation and HEIC support in ffmpeg is uneven,
     * so those, and anything else, keep only the original.
     */
    private static final Set<String> SUPPORTED_CODECS = Set.of("mjpeg", "png", "webp");

    private final ImageMetadataExtractor metadataExtractor;
    private final ImageDerivativeGenerator derivativeGenerator;
    private final MediaProcessingImageDerivativeProperties properties;
    private final ObjectStorageUploaderRegistry uploaderRegistry;

    public ImageDerivativeProcessor(
            ImageMetadataExtractor metadataExtractor,
            ImageDerivativeGenerator derivativeGenerator,
            MediaProcessingImageDerivativeProperties properties,
            ObjectStorageUploaderRegistry uploaderRegistry) {
        this.metadataExtractor = metadataExtractor;
        this.derivativeGenerator = derivativeGenerator;
        this.properties = properties;
        this.uploaderRegistry = uploaderRegistry;
    }

    /**
     * Runs the requested image targets. Unreadable or unsupported images return no derivatives instead of failing,
     * because the chat keeps showing the original.
     *
     * @param job image job being handled
     * @param source downloaded original
     * @param targets enabled and implemented targets of the job
     * @return probed metadata and uploaded derivative keys
     * @throws ImageProcessingException when a supported image cannot be resized or uploaded
     */
    public ImageDerivativeOutcome process(
            MediaProcessingJobMessage job,
            LoadedMediaSource source,
            Set<ProcessingTarget> targets) {
        ImageMetadata metadata;
        try {
            metadata = metadataExtractor.extract(source.getLocalFile(), source.getContentType());
        } catch (ImageProcessingException e) {
            logger.warn(
                    "Unreadable image jobId={} objectKey={}; keeping the original only: {}",
                    job.jobId(),
                    job.objectKey(),
                    e.getMessage());
            return new ImageDerivativeOutcome(null, null, null);
        }
        if (!SUPPORTED_CODECS.contains(metadata.codec())) {
            logger.info(
                    "Unsupported image codec={} jobId={} objectKey={}; keeping the original only",
                    metadata.codec(),
                    job.jobId(),
                    job.objectKey());
            return new ImageDerivativeOutcome(metadata, null, null);
        }

        String thumbnailObjectKey = targets.contains(ProcessingTarget.THUMBNAIL)
                ? generateAndUpload(
                        job,
                        source,
                        metadata,
                        properties.getThumbnailMaxEdge(),
                        "derived.thumbnail.jpg",
                        ImageDerivativeObjectKeys.thumbnail(job.objectKey()))
                : null;
        String previewObjectKey = targets.contains(ProcessingTarget.PREVIEW)
                ? generateAndUpload(
                        job,
                        source,
                        metadata,
                        properties.getPreviewMaxEdge(),
                        "derived.preview.jpg",
                        ImageDerivativeObjectKeys.preview(job.objectKey()))
                : null;
        return new ImageDerivativeOutcome(metadata, thumbnailObjectKey, previewObjectKey);
    }

    /**
     * Generates one derivative and uploads it.
     *
     * @param job image job being handled
     * @param source downloaded original
     * @param metadata probed source metadata
     * @param maxEdge longest edge of the derivative
     * @param workspaceFileName local file name inside the job workspace
     * @param objectKey destination object key
     * @return uploaded object key, or {@code null} when the source already fits {@code maxEdge}
     */
    private String generateAndUpload(
            MediaProcessingJobMessage job,
            LoadedMediaSource source,
            ImageMetadata metadata,
            int maxEdge,
            String workspaceFileName,
            String objectKey) {
        Optional<Path> derivative = derivativeGenerator.generate(
                source.getLocalFile(),
                source.getWorkspaceDirectory().resolve(workspaceFileName),
                metadata,
                maxEdge);
        if (derivative.isEmpty()) {
            return null;
        }
        try {
            uploaderRegistry.getUploader(job.storageProvider())
                    .upload(job.bucket(), objectKey, derivative.get(), "image/jpeg");
        } catch (ObjectStorageUploadException e) {
            throw new ImageProcessingException(
                    MediaProcessingFailureReason.IMAGE_DERIVATIVE_UPLOAD_FAILED,
                    "Failed to upload image derivative " + objectKey,
                    e);
        }
        return objectKey;
    }
}
