package com.hello.mediaprocessing.config;

import io.micronaut.context.annotation.ConfigurationProperties;
import io.micronaut.core.annotation.Introspected;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

/**
 * Binds ffprobe/ffmpeg settings used to probe images and generate their thumbnail and preview JPEGs.
 */
@ConfigurationProperties("media-processing.image-derivative")
@Introspected
@Getter
@Setter
public class MediaProcessingImageDerivativeProperties {

    @NotBlank
    private String ffprobePath = "ffprobe";

    @NotBlank
    private String ffmpegPath = "ffmpeg";

    @Min(1)
    private int timeoutSeconds = 30;

    @Min(1)
    private int thumbnailMaxEdge = 320;

    @Min(1)
    private int previewMaxEdge = 1280;

    @Min(2)
    private int jpegQuality = 3;
}
