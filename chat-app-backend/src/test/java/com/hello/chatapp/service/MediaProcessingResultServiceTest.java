package com.hello.chatapp.service;

import com.hello.chatapp.config.MediaProcessingIntegrationProperties;
import com.hello.chatapp.constant.MediaProcessingJobStatus;
import com.hello.chatapp.constant.MediaStatus;
import com.hello.chatapp.constant.MessageType;
import com.hello.chatapp.constant.ProcessingTarget;
import com.hello.chatapp.dto.MediaProcessingResultRequest;
import com.hello.chatapp.dto.MediaProcessingVideoMetadataRequest;
import com.hello.chatapp.dto.MediaProcessingVideoRenditionRequest;
import com.hello.chatapp.dto.MessageResponse;
import com.hello.chatapp.dto.MessageResponseMapper;
import com.hello.chatapp.entity.Message;
import com.hello.chatapp.entity.MessageMedia;
import com.hello.chatapp.exception.BadRequestException;
import com.hello.chatapp.repository.MessageMediaRepository;
import com.hello.chatapp.repository.MessageRepository;
import com.hello.chatapp.storage.ObjectStorageProvider;
import com.hello.chatapp.storage.ObjectStorageProviderRegistry;
import com.hello.chatapp.storage.ObjectStorageProviderType;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Covers idempotent backend application of media-processing callbacks.
 */
class MediaProcessingResultServiceTest {

    private MessageMediaRepository mediaRepository;
    private MessageRepository messageRepository;
    private ObjectStorageProviderRegistry providerRegistry;
    private MessageResponseMapper responseMapper;
    private RealtimeMessageDeliveryService deliveryService;
    private ObjectStorageProvider provider;
    private MessageMedia media;
    private Message message;
    private MediaProcessingResultService service;

    /**
     * Creates one public video message and mocked callback dependencies.
     */
    @BeforeEach
    void setUp() {
        mediaRepository = mock(MessageMediaRepository.class);
        messageRepository = mock(MessageRepository.class);
        providerRegistry = mock(ObjectStorageProviderRegistry.class);
        responseMapper = mock(MessageResponseMapper.class);
        deliveryService = mock(RealtimeMessageDeliveryService.class);
        provider = mock(ObjectStorageProvider.class);
        message = new Message();
        message.setId(10L);
        media = new MessageMedia();
        media.setId(20L);
        media.setMessage(message);
        media.setStorageProvider(ObjectStorageProviderType.MINIO);
        media.setObjectKey("media/7/video/input.mov");
        media.setStatus(MediaStatus.PROCESSING_PENDING);
        when(mediaRepository.findByIdAndMessageId(20L, 10L)).thenReturn(Optional.of(media));
        when(providerRegistry.getProvider(ObjectStorageProviderType.MINIO)).thenReturn(provider);
        when(messageRepository.findWithMediaById(10L)).thenReturn(Optional.of(message));
        when(responseMapper.toResponse(message)).thenReturn(new MessageResponse());
        MediaProcessingIntegrationProperties processingProperties = new MediaProcessingIntegrationProperties();
        ReplacedOriginalObjectCleanupService cleanupService = new ReplacedOriginalObjectCleanupService(
                mediaRepository, providerRegistry, processingProperties);
        service = new MediaProcessingResultService(
                mediaRepository,
                messageRepository,
                providerRegistry,
                responseMapper,
                deliveryService,
                cleanupService);
    }

    /**
     * Verifies a ready result switches to the canonical MP4, updates metadata, deletes the original, and republishes.
     */
    @Test
    void apply_readyResult_switchesCanonicalObjectAndDeletesOriginal() {
        when(provider.objectExists("media/7/video/input.thumbnail.jpg")).thenReturn(true);
        when(provider.objectExists("media/7/video/input.transcoded.mp4")).thenReturn(true);
        when(provider.objectExists("media/7/video/input.480p.mp4")).thenReturn(true);
        when(provider.objectExists("media/7/video/input.mov")).thenReturn(true);

        service.apply(readyRequest());

        assertThat(media.getObjectKey()).isEqualTo("media/7/video/input.transcoded.mp4");
        assertThat(media.getTranscodedObjectKey()).isEqualTo("media/7/video/input.transcoded.mp4");
        assertThat(media.getThumbnailObjectKey()).isEqualTo("media/7/video/input.thumbnail.jpg");
        assertThat(media.getRendition480pObjectKey()).isEqualTo("media/7/video/input.480p.mp4");
        assertThat(media.getRendition480pSizeBytes()).isEqualTo(40L);
        assertThat(media.getDetectedMimeType()).isEqualTo("video/mp4");
        assertThat(media.getSizeBytes()).isEqualTo(80L);
        assertThat(media.getWidth()).isEqualTo(1920);
        assertThat(media.getHeight()).isEqualTo(1080);
        assertThat(media.getDurationMs()).isEqualTo(12_345L);
        assertThat(media.getStatus()).isEqualTo(MediaStatus.MEDIA_READY);
        assertThat(media.getReplacedOriginalObjectKey()).isEqualTo("media/7/video/input.mov");
        verify(provider).deleteObject("media/7/video/input.mov");
        verify(mediaRepository).clearReplacedOriginalObjectKey(20L, "media/7/video/input.mov");
        verify(deliveryService).publishToPublic(org.mockito.ArgumentMatchers.any(MessageResponse.class));
    }

    /**
     * Verifies a duplicate ready callback does not delete again when no cleanup is pending.
     */
    @Test
    void apply_duplicateReadyResult_doesNotDeleteAgainWhenCleanupComplete() {
        media.setObjectKey("media/7/video/input.transcoded.mp4");
        media.setTranscodedObjectKey("media/7/video/input.transcoded.mp4");
        media.setStatus(MediaStatus.MEDIA_READY);

        service.apply(readyRequest());

        verify(provider, never()).deleteObject("media/7/video/input.mov");
        verify(mediaRepository, never()).clearReplacedOriginalObjectKey(20L, "media/7/video/input.mov");
        assertThat(media.getStatus()).isEqualTo(MediaStatus.MEDIA_READY);
    }

    /**
     * Verifies a duplicate ready callback retries persisted original cleanup after the canonical switch.
     */
    @Test
    void apply_duplicateReadyResult_retriesPendingOriginalCleanup() {
        media.setObjectKey("media/7/video/input.transcoded.mp4");
        media.setTranscodedObjectKey("media/7/video/input.transcoded.mp4");
        media.setReplacedOriginalObjectKey("media/7/video/input.mov");
        media.setStatus(MediaStatus.MEDIA_READY);
        when(provider.objectExists("media/7/video/input.mov")).thenReturn(true);

        service.apply(readyRequest());

        verify(provider).deleteObject("media/7/video/input.mov");
        verify(mediaRepository).clearReplacedOriginalObjectKey(20L, "media/7/video/input.mov");
        assertThat(media.getStatus()).isEqualTo(MediaStatus.MEDIA_READY);
    }

    /**
     * Verifies a failed original delete keeps pending cleanup instead of depending on AfterCommit logging.
     */
    @Test
    void apply_readyResult_deleteFailureLeavesPendingCleanup() {
        when(provider.objectExists("media/7/video/input.thumbnail.jpg")).thenReturn(true);
        when(provider.objectExists("media/7/video/input.transcoded.mp4")).thenReturn(true);
        when(provider.objectExists("media/7/video/input.480p.mp4")).thenReturn(true);
        when(provider.objectExists("media/7/video/input.mov")).thenReturn(true);
        doThrow(new IllegalStateException("MinIO unavailable")).when(provider).deleteObject("media/7/video/input.mov");

        service.apply(readyRequest());

        assertThat(media.getStatus()).isEqualTo(MediaStatus.MEDIA_READY);
        assertThat(media.getReplacedOriginalObjectKey()).isEqualTo("media/7/video/input.mov");
        verify(mediaRepository, never()).clearReplacedOriginalObjectKey(20L, "media/7/video/input.mov");
        verify(deliveryService).publishToPublic(org.mockito.ArgumentMatchers.any(MessageResponse.class));
    }

    /**
     * Verifies a failed worker result preserves the original object and marks processing failed.
     */
    @Test
    void apply_failedResult_preservesOriginal() {
        MediaProcessingResultRequest request = new MediaProcessingResultRequest(
                "media-20",
                10L,
                20L,
                MediaProcessingJobStatus.PROCESSING_FAILED,
                null,
                Set.of(),
                Set.of(ProcessingTarget.TRANSCODE),
                "media/7/video/input.mov",
                null,
                null,
                null,
                null,
                false,
                java.util.List.of());

        service.apply(request);

        assertThat(media.getObjectKey()).isEqualTo("media/7/video/input.mov");
        assertThat(media.getStatus()).isEqualTo(MediaStatus.PROCESSING_FAILED);
        verify(provider, never()).deleteObject(org.mockito.ArgumentMatchers.anyString());
    }

    /**
     * Verifies that an image keeps its original object and gains its thumbnail, preview and display size.
     */
    @Test
    void apply_imageReadyResult_addsDerivativesAndKeepsOriginal() {
        useImageMedia();
        when(provider.objectExists("media/7/image/photo.thumbnail.jpg")).thenReturn(true);
        when(provider.objectExists("media/7/image/photo.preview.jpg")).thenReturn(true);

        service.apply(imageReadyRequest("media/7/image/photo.thumbnail.jpg", "media/7/image/photo.preview.jpg"));

        assertThat(media.getObjectKey()).isEqualTo("media/7/image/photo.jpg");
        assertThat(media.getSizeBytes()).isEqualTo(5_000_000L);
        assertThat(media.getThumbnailObjectKey()).isEqualTo("media/7/image/photo.thumbnail.jpg");
        assertThat(media.getPreviewObjectKey()).isEqualTo("media/7/image/photo.preview.jpg");
        assertThat(media.getTranscodedObjectKey()).isNull();
        assertThat(media.getReplacedOriginalObjectKey()).isNull();
        assertThat(media.getWidth()).isEqualTo(3000);
        assertThat(media.getHeight()).isEqualTo(4000);
        assertThat(media.getDurationMs()).isNull();
        assertThat(media.getDetectedMimeType()).isEqualTo("image/jpeg");
        assertThat(media.getStatus()).isEqualTo(MediaStatus.MEDIA_READY);
        verify(provider, never()).deleteObject(org.mockito.ArgumentMatchers.anyString());
        verify(deliveryService).publishToPublic(org.mockito.ArgumentMatchers.any(MessageResponse.class));
    }

    /**
     * Verifies that an image without derivatives (small or unsupported) still becomes ready.
     */
    @Test
    void apply_imageReadyWithoutDerivatives_marksReady() {
        useImageMedia();

        service.apply(imageReadyRequest(null, null));

        assertThat(media.getStatus()).isEqualTo(MediaStatus.MEDIA_READY);
        assertThat(media.getThumbnailObjectKey()).isNull();
        assertThat(media.getPreviewObjectKey()).isNull();
        assertThat(media.getObjectKey()).isEqualTo("media/7/image/photo.jpg");
    }

    /**
     * Verifies that a preview key pointing at a missing object is rejected before the row changes.
     */
    @Test
    void apply_imageMissingPreviewObject_rejectsCallback() {
        useImageMedia();
        when(provider.objectExists("media/7/image/photo.thumbnail.jpg")).thenReturn(true);

        assertThatThrownBy(() -> service.apply(
                imageReadyRequest("media/7/image/photo.thumbnail.jpg", "media/7/image/photo.preview.jpg")))
                .isInstanceOf(BadRequestException.class);
        assertThat(media.getStatus()).isEqualTo(MediaStatus.PROCESSING_PENDING);
        verify(deliveryService, never()).publishToPublic(org.mockito.ArgumentMatchers.any());
    }

    /**
     * Verifies that a duplicate callback for a finished image changes nothing and does not republish.
     */
    @Test
    void apply_duplicateImageReadyResult_isIgnored() {
        useImageMedia();
        media.setStatus(MediaStatus.MEDIA_READY);

        service.apply(imageReadyRequest("media/7/image/other.thumbnail.jpg", null));

        assertThat(media.getThumbnailObjectKey()).isNull();
        verify(deliveryService, never()).publishToPublic(org.mockito.ArgumentMatchers.any());
    }

    /**
     * Verifies that an image batch is republished once: not while another image is still processing,
     * and only after the last image's callback.
     */
    @Test
    void apply_imageBatch_republishesOnlyAfterLastAttachmentFinishes() {
        useImageMedia();
        MessageMedia other = new MessageMedia();
        other.setId(21L);
        other.setMessage(message);
        other.setStatus(MediaStatus.PROCESSING_PENDING);
        message.getAttachments().add(media);
        message.getAttachments().add(other);

        service.apply(imageReadyRequest(null, null));

        verify(deliveryService, never()).publishToPublic(org.mockito.ArgumentMatchers.any());

        other.setStatus(MediaStatus.MEDIA_READY);
        media.setStatus(MediaStatus.PROCESSING_PENDING);
        service.apply(imageReadyRequest(null, null));

        verify(deliveryService).publishToPublic(org.mockito.ArgumentMatchers.any(MessageResponse.class));
    }

    /**
     * Turns the fixture into a pending JPEG attachment of an image message.
     */
    private void useImageMedia() {
        message.setMessageType(MessageType.IMAGE);
        media.setObjectKey("media/7/image/photo.jpg");
        media.setSizeBytes(5_000_000L);
    }

    /**
     * Builds a ready image callback.
     *
     * @param thumbnailObjectKey uploaded thumbnail, or {@code null}
     * @param previewObjectKey uploaded preview, or {@code null}
     * @return ready callback request
     */
    private MediaProcessingResultRequest imageReadyRequest(String thumbnailObjectKey, String previewObjectKey) {
        return new MediaProcessingResultRequest(
                "media-20",
                10L,
                20L,
                MediaProcessingJobStatus.MEDIA_READY,
                new MediaProcessingVideoMetadataRequest(0L, 3000, 4000, "image/jpeg", "jpeg_pipe", "mjpeg", null),
                Set.of(ProcessingTarget.METADATA, ProcessingTarget.THUMBNAIL, ProcessingTarget.PREVIEW),
                Set.of(),
                "media/7/image/photo.jpg",
                thumbnailObjectKey,
                previewObjectKey,
                null,
                null,
                false,
                java.util.List.of());
    }

    /**
     * Builds a successful derived-MP4 callback.
     *
     * @return ready callback request
     */
    private MediaProcessingResultRequest readyRequest() {
        return new MediaProcessingResultRequest(
                "media-20",
                10L,
                20L,
                MediaProcessingJobStatus.MEDIA_READY,
                new MediaProcessingVideoMetadataRequest(
                        12_345L, 1920, 1080, "video/quicktime", "mov", "h264", "aac"),
                Set.of(ProcessingTarget.METADATA, ProcessingTarget.TRANSCODE),
                Set.of(),
                "media/7/video/input.mov",
                "media/7/video/input.thumbnail.jpg",
                null,
                "media/7/video/input.transcoded.mp4",
                80L,
                false,
                java.util.List.of(new MediaProcessingVideoRenditionRequest(
                        "media/7/video/input.480p.mp4",
                        "video/mp4",
                        854,
                        480,
                        40L)));
    }
}
