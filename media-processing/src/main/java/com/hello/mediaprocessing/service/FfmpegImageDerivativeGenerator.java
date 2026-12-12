package com.hello.mediaprocessing.service;

import com.hello.mediaprocessing.config.MediaProcessingImageDerivativeProperties;
import com.hello.mediaprocessing.constant.MediaProcessingFailureReason;
import com.hello.mediaprocessing.exception.ImageProcessingException;
import com.hello.mediaprocessing.model.ImageMetadata;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeoutException;

/**
 * Uses ffmpeg to write a downscaled JPEG of an image, flattened onto white.
 * ffmpeg applies the EXIF orientation by default, so the command must never pass {@code -noautorotate}.
 */
@Singleton
public class FfmpegImageDerivativeGenerator implements ImageDerivativeGenerator {

    private final MediaProcessingImageDerivativeProperties properties;

    public FfmpegImageDerivativeGenerator(MediaProcessingImageDerivativeProperties properties) {
        this.properties = properties;
    }

    /**
     * Writes the JPEG, or returns empty when the source is not larger than {@code maxEdge}.
     *
     * @param sourceFile local source image
     * @param outputFile destination JPEG path
     * @param metadata probed display dimensions of the source
     * @param maxEdge maximum length of the longest edge in pixels
     * @return generated file, or empty when no downscale is needed
     */
    @Override
    public Optional<Path> generate(Path sourceFile, Path outputFile, ImageMetadata metadata, int maxEdge) {
        if (Math.max(metadata.width(), metadata.height()) <= maxEdge) {
            return Optional.empty();
        }
        try {
            Files.createDirectories(outputFile.getParent());
            ImageCommandRunner.Output output = ImageCommandRunner.run(
                    buildCommand(sourceFile, outputFile, metadata, maxEdge),
                    Duration.ofSeconds(properties.getTimeoutSeconds()));
            if (output.exitCode() != 0) {
                throw failure("ffmpeg failed to resize " + sourceFile + ": " + output.stderr().trim(), null);
            }
            if (!Files.isRegularFile(outputFile) || Files.size(outputFile) <= 0) {
                throw failure("ffmpeg produced an empty image derivative for " + sourceFile, null);
            }
            return Optional.of(outputFile);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw failure("Interrupted while resizing " + sourceFile, e);
        } catch (IOException | TimeoutException e) {
            throw failure("Failed to resize " + sourceFile, e);
        }
    }

    /**
     * Builds the ffmpeg command: scale the first frame, overlay it on a white canvas of the same size, encode JPEG.
     *
     * @param sourceFile input image
     * @param outputFile destination JPEG
     * @param metadata display dimensions of the source
     * @param maxEdge maximum longest edge
     * @return command arguments passed to {@link ProcessBuilder}
     */
    List<String> buildCommand(Path sourceFile, Path outputFile, ImageMetadata metadata, int maxEdge) {
        double scale = maxEdge / (double) Math.max(metadata.width(), metadata.height());
        int width = Math.max(1, (int) Math.round(metadata.width() * scale));
        int height = Math.max(1, (int) Math.round(metadata.height() * scale));
        return List.of(
                properties.getFfmpegPath(),
                "-v", "error",
                "-y",
                "-i", sourceFile.toString(),
                "-f", "lavfi",
                "-i", "color=c=white:s=" + width + "x" + height,
                "-filter_complex",
                "[0:v]scale=" + width + ":" + height + ",format=rgba[fg];"
                        + "[1:v][fg]overlay=format=auto,format=yuvj420p",
                "-frames:v", "1",
                "-q:v", String.valueOf(properties.getJpegQuality()),
                outputFile.toString());
    }

    /**
     * Builds the typed exception used for every resize failure.
     *
     * @param message failure description
     * @param cause underlying error, or {@code null}
     * @return exception to throw
     */
    private ImageProcessingException failure(String message, Throwable cause) {
        return new ImageProcessingException(MediaProcessingFailureReason.IMAGE_DERIVATIVE_FAILED, message, cause);
    }
}
