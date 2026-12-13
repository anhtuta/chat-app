package com.hello.mediaprocessing.messaging;

import com.hello.mediaprocessing.model.MediaProcessingJobMessage;
import com.hello.mediaprocessing.service.MediaProcessingJobHandler;
import com.hello.mediaprocessing.storage.ObjectStorageConnectionCheck;
import io.micronaut.context.annotation.Requires;
import io.micronaut.rabbitmq.annotation.Queue;
import io.micronaut.rabbitmq.annotation.RabbitListener;
import jakarta.validation.Valid;

/**
 * RabbitMQ listener that hands queued video and image processing jobs to the worker handler.
 * Each queue has its own consumer and channel.
 */
@RabbitListener
@Requires(property = "media-processing.worker.enabled", value = "true")
@Requires(property = "media-processing.worker.handoff", value = "RABBITMQ")
public class MediaProcessingJobConsumer {

    private final MediaProcessingJobHandler jobHandler;

    /**
     * Requires successful storage verification before RabbitMQ registers this consumer.
     *
     * @param jobHandler handler for incoming jobs
     * @param storageCheck initialized startup check
     */
    public MediaProcessingJobConsumer(MediaProcessingJobHandler jobHandler, ObjectStorageConnectionCheck storageCheck) {
        this.jobHandler = jobHandler;
    }

    /**
     * Receives a single validated job message from the configured RabbitMQ queue.
     *
     * @param job queue payload describing the source media and requested outputs
     */
    @Queue("${media-processing.worker.queue}")
    public void receive(@Valid MediaProcessingJobMessage job) {
        jobHandler.handle(job);
    }

    /**
     * Receives a single image job from its own queue, so short image jobs never wait behind a long video transcode.
     *
     * @param job queue payload describing the source image and requested outputs
     */
    @Queue("${media-processing.worker.image-queue}")
    public void receiveImage(@Valid MediaProcessingJobMessage job) {
        jobHandler.handle(job);
    }
}
