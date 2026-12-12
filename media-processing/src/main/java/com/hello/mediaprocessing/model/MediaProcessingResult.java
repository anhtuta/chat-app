package com.hello.mediaprocessing.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.hello.mediaprocessing.constant.MediaProcessingJobStatus;
import com.hello.mediaprocessing.constant.ProcessingTarget;

import java.util.List;
import java.util.Set;

import io.micronaut.serde.annotation.Serdeable;

/**
 * Represents the normalized worker output that a later integration phase can send back to the backend.
 *
 * @param jobId processing job identifier
 * @param messageId parent chat message identifier
 * @param mediaId media row identifier
 * @param status resulting worker status after the current processing step
 * @param videoMetadata extracted video metadata for the processed source
 * @param completedTargets targets completed during the current worker execution
 * @param pendingTargets targets still waiting on later phases
 * @param originalObjectKey source object key processed by the worker
 * @param thumbnailObjectKey object key of the generated video poster or image thumbnail, or {@code null} when poster generation did not run
 * @param previewObjectKey object key of the generated image preview, or {@code null} when none was generated
 * @param transcodedObjectKey object key of the canonical playback MP4, or {@code null} when transcode did not run
 * @param canonicalObjectSize size of the canonical playback object, or {@code null} when unavailable
 * @param reusedOriginalObject {@code true} when the original upload is already the playback asset
 * @param videoRenditions secondary playback renditions produced by the worker
 */
@Serdeable
@JsonInclude(JsonInclude.Include.ALWAYS)
public record MediaProcessingResult(
        String jobId,
        Long messageId,
        Long mediaId,
        MediaProcessingJobStatus status,
        VideoMetadata videoMetadata,
        Set<ProcessingTarget> completedTargets,
        Set<ProcessingTarget> pendingTargets,
        String originalObjectKey,
        String thumbnailObjectKey,
        String previewObjectKey,
        String transcodedObjectKey,
        Long canonicalObjectSize,
        boolean reusedOriginalObject,
        List<VideoRenditionResult> videoRenditions) {
}
