package com.hello.chatapp.service;

import com.hello.chatapp.config.MediaProcessingIntegrationProperties;
import com.hello.chatapp.constant.MediaStatus;
import com.hello.chatapp.constant.MessageType;
import com.hello.chatapp.constant.ProcessingTarget;
import com.hello.chatapp.entity.Message;
import com.hello.chatapp.entity.MessageMedia;
import com.hello.chatapp.model.MediaProcessingJobMessage;
import com.hello.chatapp.repository.MessageMediaRepository;
import com.hello.chatapp.repository.MessageRepository;
import com.hello.chatapp.storage.ObjectStorageProviderType;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Covers publication of video (Phase 7) and image (Phase 12a) processing jobs to RabbitMQ.
 */
class RabbitMediaProcessingServiceTest {

    /**
     * Verifies one stable job is published for a committed video attachment.
     */
    @Test
    void enqueueProcessing_video_publishesWorkerContract() {
        MessageRepository messageRepository = mock(MessageRepository.class);
        MessageMediaRepository mediaRepository = mock(MessageMediaRepository.class);
        RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
        MediaProcessingIntegrationProperties properties = enabledProperties();
        Message message = new Message();
        message.setId(10L);
        message.setMessageType(MessageType.VIDEO);
        MessageMedia media = videoMedia(message);
        when(messageRepository.findById(10L)).thenReturn(Optional.of(message));
        when(mediaRepository.findByMessageIdOrderByAttachmentOrderAscIdAsc(10L)).thenReturn(List.of(media));

        new RabbitMediaProcessingService(messageRepository, mediaRepository, rabbitTemplate, properties)
                .enqueueProcessing(10L);

        ArgumentCaptor<MediaProcessingJobMessage> jobCaptor =
                ArgumentCaptor.forClass(MediaProcessingJobMessage.class);
        verify(rabbitTemplate).convertAndSend(
                org.mockito.ArgumentMatchers.eq("media.processing"),
                org.mockito.ArgumentMatchers.eq("media.processing.video"),
                jobCaptor.capture());
        MediaProcessingJobMessage job = jobCaptor.getValue();
        assertThat(job.jobId()).isEqualTo("media-20");
        assertThat(job.messageId()).isEqualTo(10L);
        assertThat(job.mediaId()).isEqualTo(20L);
        assertThat(job.objectKey()).isEqualTo("media/7/video/input.mov");
        assertThat(job.processingTargets())
                    .containsExactly(
                            ProcessingTarget.METADATA,
                            ProcessingTarget.THUMBNAIL,
                            ProcessingTarget.TRANSCODE);
    }

    /**
     * Verifies that each image of a batch gets its own job on the image routing key.
     */
    @Test
    void enqueueProcessing_imageBatch_publishesOneImageJobPerAttachment() {
        MessageRepository messageRepository = mock(MessageRepository.class);
        MessageMediaRepository mediaRepository = mock(MessageMediaRepository.class);
        RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
        Message message = new Message();
        message.setId(11L);
        message.setMessageType(MessageType.IMAGE);
        when(messageRepository.findById(11L)).thenReturn(Optional.of(message));
        when(mediaRepository.findByMessageIdOrderByAttachmentOrderAscIdAsc(11L))
                .thenReturn(List.of(imageMedia(message, 30L), imageMedia(message, 31L)));

        new RabbitMediaProcessingService(messageRepository, mediaRepository, rabbitTemplate, enabledProperties())
                .enqueueProcessing(11L);

        ArgumentCaptor<MediaProcessingJobMessage> jobCaptor =
                ArgumentCaptor.forClass(MediaProcessingJobMessage.class);
        verify(rabbitTemplate, times(2)).convertAndSend(
                org.mockito.ArgumentMatchers.eq("media.processing"),
                org.mockito.ArgumentMatchers.eq("media.processing.image"),
                jobCaptor.capture());
        assertThat(jobCaptor.getAllValues())
                .extracting(MediaProcessingJobMessage::jobId)
                .containsExactly("media-30", "media-31");
        MediaProcessingJobMessage job = jobCaptor.getAllValues().getFirst();
        assertThat(job.messageType()).isEqualTo(MessageType.IMAGE);
        assertThat(job.processingTargets())
                .containsExactly(ProcessingTarget.METADATA, ProcessingTarget.THUMBNAIL, ProcessingTarget.PREVIEW);
    }

    /**
     * Verifies that a failed publish does not stop the remaining images of the batch from being published.
     */
    @Test
    void enqueueProcessing_imageBatch_failedPublishDoesNotStopOtherJobs() {
        MessageRepository messageRepository = mock(MessageRepository.class);
        MessageMediaRepository mediaRepository = mock(MessageMediaRepository.class);
        RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
        Message message = new Message();
        message.setId(13L);
        message.setMessageType(MessageType.IMAGE);
        when(messageRepository.findById(13L)).thenReturn(Optional.of(message));
        when(mediaRepository.findByMessageIdOrderByAttachmentOrderAscIdAsc(13L))
                .thenReturn(List.of(imageMedia(message, 40L), imageMedia(message, 41L)));
        doThrow(new AmqpException("broker down"))
                .doNothing()
                .when(rabbitTemplate)
                .convertAndSend(anyString(), anyString(), any(MediaProcessingJobMessage.class));

        new RabbitMediaProcessingService(messageRepository, mediaRepository, rabbitTemplate, enabledProperties())
                .enqueueProcessing(13L);

        verify(rabbitTemplate, times(2))
                .convertAndSend(anyString(), anyString(), any(MediaProcessingJobMessage.class));
    }

    /**
     * Verifies that audio and file messages are not published.
     */
    @Test
    void enqueueProcessing_audio_doesNotPublish() {
        MessageRepository messageRepository = mock(MessageRepository.class);
        RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
        Message message = new Message();
        message.setId(12L);
        message.setMessageType(MessageType.AUDIO);
        when(messageRepository.findById(12L)).thenReturn(Optional.of(message));

        new RabbitMediaProcessingService(
                messageRepository,
                mock(MessageMediaRepository.class),
                rabbitTemplate,
                enabledProperties())
                .enqueueProcessing(12L);

        verifyNoInteractions(rabbitTemplate);
    }

    /**
     * Verifies disabled integration does not load or publish work.
     */
    @Test
    void enqueueProcessing_disabled_doesNotPublish() {
        MessageRepository messageRepository = mock(MessageRepository.class);
        MessageMediaRepository mediaRepository = mock(MessageMediaRepository.class);
        RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);

        new RabbitMediaProcessingService(
                messageRepository,
                mediaRepository,
                rabbitTemplate,
                new MediaProcessingIntegrationProperties())
                .enqueueProcessing(10L);

        verify(messageRepository, never()).findById(10L);
        verifyNoInteractions(rabbitTemplate);
    }

    /**
     * Builds enabled integration properties with the default topology.
     *
     * @return enabled properties
     */
    private MediaProcessingIntegrationProperties enabledProperties() {
        MediaProcessingIntegrationProperties properties = new MediaProcessingIntegrationProperties();
        properties.setEnabled(true);
        return properties;
    }

    /**
     * Builds a persisted JPEG attachment for publisher tests.
     *
     * @param message parent image message
     * @param id media row id
     * @return media attachment
     */
    private MessageMedia imageMedia(Message message, Long id) {
        MessageMedia media = new MessageMedia();
        media.setId(id);
        media.setMessage(message);
        media.setStorageProvider(ObjectStorageProviderType.MINIO);
        media.setBucket("chat-media");
        media.setObjectKey("media/7/image/photo-" + id + ".jpg");
        media.setOriginalFilename("photo.jpg");
        media.setDeclaredMimeType("image/jpeg");
        media.setSizeBytes(100L);
        media.setStatus(MediaStatus.PROCESSING_PENDING);
        return media;
    }

    /**
     * Builds a persisted MOV attachment for publisher tests.
     *
     * @param message parent video message
     * @return media attachment
     */
    private MessageMedia videoMedia(Message message) {
        MessageMedia media = new MessageMedia();
        media.setId(20L);
        media.setMessage(message);
        media.setStorageProvider(ObjectStorageProviderType.MINIO);
        media.setBucket("chat-media");
        media.setObjectKey("media/7/video/input.mov");
        media.setOriginalFilename("input.mov");
        media.setDeclaredMimeType("video/quicktime");
        media.setSizeBytes(100L);
        media.setStatus(MediaStatus.PROCESSING_PENDING);
        return media;
    }
}
