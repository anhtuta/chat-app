package com.hello.chatapp.service;

import com.hello.chatapp.config.MediaProcessingIntegrationProperties;
import com.hello.chatapp.constant.MessageType;
import com.hello.chatapp.constant.ProcessingTarget;
import com.hello.chatapp.entity.Message;
import com.hello.chatapp.entity.MessageMedia;
import com.hello.chatapp.exception.NotFoundException;
import com.hello.chatapp.model.MediaProcessingJobMessage;
import com.hello.chatapp.repository.MessageMediaRepository;
import com.hello.chatapp.repository.MessageRepository;
import java.util.List;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

/**
 * Publishes post-commit video and image processing jobs to their RabbitMQ work queues.
 */
@Service
public class RabbitMediaProcessingService implements MediaProcessingService {

    private static final Logger logger = LoggerFactory.getLogger(RabbitMediaProcessingService.class);
    private static final List<ProcessingTarget> VIDEO_TARGETS =
            List.of(ProcessingTarget.METADATA, ProcessingTarget.THUMBNAIL, ProcessingTarget.TRANSCODE);
    private static final List<ProcessingTarget> IMAGE_TARGETS =
            List.of(ProcessingTarget.METADATA, ProcessingTarget.THUMBNAIL, ProcessingTarget.PREVIEW);

    private final MessageRepository messageRepository;
    private final MessageMediaRepository messageMediaRepository;
    private final RabbitTemplate rabbitTemplate;
    private final MediaProcessingIntegrationProperties properties;

    public RabbitMediaProcessingService(
            MessageRepository messageRepository,
            MessageMediaRepository messageMediaRepository,
            RabbitTemplate rabbitTemplate,
            MediaProcessingIntegrationProperties properties) {
        this.messageRepository = messageRepository;
        this.messageMediaRepository = messageMediaRepository;
        this.rabbitTemplate = rabbitTemplate;
        this.properties = properties;
    }

    /**
     * Publishes one job per video or image attachment. The caller invokes this only after the message transaction
     * commits. A failed publish is logged and does not stop the remaining attachments.
     *
     * @param messageId committed media-message identifier
     */
    @Override
    public void enqueueProcessing(Long messageId) {
        Long safeMessageId = Objects.requireNonNull(messageId, "messageId must not be null");
        if (!properties.isEnabled()) {
            logger.info("Media-processing integration disabled; leaving messageId={} pending", safeMessageId);
            return;
        }

        Message message = messageRepository.findById(safeMessageId)
                .orElseThrow(() -> new NotFoundException("Message with id " + safeMessageId + " not found"));
        MessageType messageType = message.getMessageType();
        if (messageType != MessageType.VIDEO && messageType != MessageType.IMAGE) {
            logger.debug("Skipping external media processing for {} messageId={}", messageType, safeMessageId);
            return;
        }
        boolean image = messageType == MessageType.IMAGE;
        String routingKey = image ? properties.getImageRoutingKey() : properties.getRoutingKey();

        List<MessageMedia> attachments =
                messageMediaRepository.findByMessageIdOrderByAttachmentOrderAscIdAsc(safeMessageId);
        for (MessageMedia media : attachments) {
            MediaProcessingJobMessage job = new MediaProcessingJobMessage(
                    "media-" + media.getId(),
                    safeMessageId,
                    media.getId(),
                    messageType,
                    media.getStorageProvider(),
                    media.getBucket(),
                    media.getObjectKey(),
                    media.getDeclaredMimeType(),
                    image ? IMAGE_TARGETS : VIDEO_TARGETS);
            try {
                rabbitTemplate.convertAndSend(properties.getExchange(), routingKey, job);
            } catch (AmqpException e) {
                // TODO: A job that fails to publish stays PROCESSING_PENDING and nothing republishes it, which also
                //  holds back the batch update of its siblings. A durable outbox (t-29 Phase 13) is the real fix.
                logger.error(
                        "Failed to publish media-processing jobId={} messageId={} mediaId={}",
                        job.jobId(),
                        safeMessageId,
                        media.getId(),
                        e);
                continue;
            }
            logger.info(
                    "Published media-processing jobId={} messageId={} mediaId={} objectKey={}",
                    job.jobId(),
                    safeMessageId,
                    media.getId(),
                    media.getObjectKey());
        }
    }
}
