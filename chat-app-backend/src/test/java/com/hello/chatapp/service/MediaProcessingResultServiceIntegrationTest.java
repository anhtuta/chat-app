package com.hello.chatapp.service;

import com.hello.chatapp.constant.MediaProcessingJobStatus;
import com.hello.chatapp.constant.MediaStatus;
import com.hello.chatapp.constant.MessageType;
import com.hello.chatapp.constant.ProcessingTarget;
import com.hello.chatapp.dto.MediaProcessingResultRequest;
import com.hello.chatapp.dto.MediaProcessingVideoMetadataRequest;
import com.hello.chatapp.dto.MessageResponse;
import com.hello.chatapp.dto.MessageResponseMapper;
import com.hello.chatapp.entity.Message;
import com.hello.chatapp.entity.MessageMedia;
import com.hello.chatapp.entity.User;
import com.hello.chatapp.repository.MessageMediaRepository;
import com.hello.chatapp.repository.MessageRepository;
import com.hello.chatapp.repository.UserRepository;
import com.hello.chatapp.storage.ObjectStorageProvider;
import com.hello.chatapp.storage.ObjectStorageProviderRegistry;
import com.hello.chatapp.storage.ObjectStorageProviderType;
import com.hello.chatapp.support.IsolatedH2DataSourceSupport;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Covers image callbacks against a real database and real commits, so the post-commit "other attachments still
 * pending" check reads what the other callbacks committed.
 */
@DataJpaTest
@Import(MediaProcessingResultService.class)
@DirtiesContext
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class MediaProcessingResultServiceIntegrationTest {

    /**
     * Gives this test class its own in-memory database.
     */
    @DynamicPropertySource
    static void registerIsolatedDataSource(DynamicPropertyRegistry registry) {
        IsolatedH2DataSourceSupport.register(registry, MediaProcessingResultServiceIntegrationTest.class);
    }

    @Autowired
    private MediaProcessingResultService resultService;

    @Autowired
    private MessageMediaRepository messageMediaRepository;

    @Autowired
    private MessageRepository messageRepository;

    @Autowired
    private UserRepository userRepository;

    @MockitoBean
    private ObjectStorageProviderRegistry storageProviderRegistry;

    @MockitoBean
    private MessageResponseMapper messageResponseMapper;

    @MockitoBean
    private RealtimeMessageDeliveryService realtimeMessageDeliveryService;

    @MockitoBean
    private ReplacedOriginalObjectCleanupService replacedOriginalObjectCleanupService;

    /**
     * Each callback commits on its own. The first of two images must not republish; the second must, and both rows
     * must keep their original object and gain their derivatives.
     */
    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void apply_twoImageBatch_republishesOnceAfterSecondCallback() {
        ObjectStorageProvider provider = mock(ObjectStorageProvider.class);
        when(provider.objectExists(anyString())).thenReturn(true);
        when(storageProviderRegistry.getProvider(ObjectStorageProviderType.S3)).thenReturn(provider);
        when(messageResponseMapper.toResponse(any(Message.class))).thenReturn(new MessageResponse());
        Message message = saveImageMessage();
        MessageMedia first = saveImage(message, "media/1/image/a.jpg");
        MessageMedia second = saveImage(message, "media/1/image/b.jpg");

        resultService.apply(readyRequest(message.getId(), first));

        verify(realtimeMessageDeliveryService, never()).publishToPublic(any());

        resultService.apply(readyRequest(message.getId(), second));

        verify(realtimeMessageDeliveryService).publishToPublic(any(MessageResponse.class));
        MessageMedia stored = messageMediaRepository.findById(first.getId()).orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(MediaStatus.MEDIA_READY);
        assertThat(stored.getObjectKey()).isEqualTo("media/1/image/a.jpg");
        assertThat(stored.getThumbnailObjectKey()).isEqualTo("media/1/image/a.thumbnail.jpg");
        assertThat(stored.getPreviewObjectKey()).isEqualTo("media/1/image/a.preview.jpg");
        assertThat(stored.getWidth()).isEqualTo(3000);
        assertThat(stored.getDurationMs()).isNull();
    }

    /**
     * Persists a public image message.
     *
     * @return saved message
     */
    private Message saveImageMessage() {
        Message message = new Message();
        message.setUser(userRepository.saveAndFlush(new User("image-sender", "secret", "Image Sender")));
        message.setMessageType(MessageType.IMAGE);
        return messageRepository.saveAndFlush(message);
    }

    /**
     * Persists one pending image attachment.
     *
     * @param message parent message
     * @param objectKey original object key
     * @return saved attachment
     */
    private MessageMedia saveImage(Message message, String objectKey) {
        MessageMedia media = new MessageMedia();
        media.setMessage(message);
        media.setStorageProvider(ObjectStorageProviderType.S3);
        media.setBucket("chat-media");
        media.setObjectKey(objectKey);
        media.setOriginalFilename("photo.jpg");
        media.setDeclaredMimeType("image/jpeg");
        media.setSizeBytes(5_000_000L);
        media.setStatus(MediaStatus.PROCESSING_PENDING);
        return messageMediaRepository.saveAndFlush(media);
    }

    /**
     * Builds the ready callback the worker sends for a large JPEG.
     *
     * @param messageId parent message id
     * @param media attachment the callback is for
     * @return ready callback request
     */
    private MediaProcessingResultRequest readyRequest(Long messageId, MessageMedia media) {
        String stem = media.getObjectKey().replace(".jpg", "");
        return new MediaProcessingResultRequest(
                "media-" + media.getId(),
                messageId,
                media.getId(),
                MediaProcessingJobStatus.MEDIA_READY,
                new MediaProcessingVideoMetadataRequest(0L, 3000, 4000, "image/jpeg", "jpeg_pipe", "mjpeg", null),
                Set.of(ProcessingTarget.METADATA, ProcessingTarget.THUMBNAIL, ProcessingTarget.PREVIEW),
                Set.of(),
                media.getObjectKey(),
                stem + ".thumbnail.jpg",
                stem + ".preview.jpg",
                null,
                null,
                false,
                List.of());
    }
}
