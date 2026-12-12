package com.hello.mediaprocessing.service;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hello.mediaprocessing.config.MediaProcessingImageDerivativeProperties;
import com.hello.mediaprocessing.constant.MediaProcessingFailureReason;
import com.hello.mediaprocessing.exception.ImageProcessingException;
import com.hello.mediaprocessing.model.ImageMetadata;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;

/**
 * Uses ffprobe to read the display size and codec of a downloaded image.
 */
@Singleton
public class FfprobeImageMetadataExtractor implements ImageMetadataExtractor {

    private static final Map<String, String> MIME_TYPES_BY_CODEC = Map.of(
            "mjpeg", "image/jpeg",
            "png", "image/png",
            "webp", "image/webp",
            "gif", "image/gif");

    private final MediaProcessingImageDerivativeProperties properties;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public FfprobeImageMetadataExtractor(MediaProcessingImageDerivativeProperties properties) {
        this.properties = properties;
    }

    /**
     * Runs ffprobe on the first frame and returns its display size, swapping width and height for 90/270° rotation.
     *
     * @param localFile local image file inside the worker workspace
     * @param fallbackMimeType MIME type declared at upload, used when the codec is unknown
     * @return normalized image metadata
     */
    @Override
    public ImageMetadata extract(Path localFile, String fallbackMimeType) {
        try {
            ImageCommandRunner.Output output = ImageCommandRunner.run(
                    buildCommand(localFile),
                    Duration.ofSeconds(properties.getTimeoutSeconds()));
            if (output.exitCode() != 0) {
                throw failure("ffprobe failed for " + localFile + ": " + output.stderr().trim(), null);
            }
            return parseProbeOutput(output.stdout(), fallbackMimeType);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw failure("Interrupted while probing image " + localFile, e);
        } catch (IOException | TimeoutException e) {
            throw failure("Failed to probe image " + localFile, e);
        }
    }

    /**
     * Parses ffprobe JSON into image metadata.
     *
     * @param stdout ffprobe JSON output
     * @param fallbackMimeType MIME type used when the codec is unknown
     * @return normalized image metadata
     */
    ImageMetadata parseProbeOutput(String stdout, String fallbackMimeType) {
        FfprobeResponse response;
        try {
            response = objectMapper.readValue(stdout, FfprobeResponse.class);
        } catch (IOException e) {
            throw failure("Failed to parse ffprobe JSON output", e);
        }
        if (response.streams() == null || response.streams().isEmpty()) {
            throw failure("ffprobe did not return an image stream", null);
        }
        FfprobeStream stream = response.streams().getFirst();
        if (stream.width() == null || stream.height() == null || stream.width() <= 0 || stream.height() <= 0) {
            throw failure("ffprobe did not return image dimensions", null);
        }

        boolean quarterTurn = Math.abs(Math.round(resolveRotation(response))) % 180 == 90;
        String codec = stream.codec_name();
        return new ImageMetadata(
                quarterTurn ? stream.height() : stream.width(),
                quarterTurn ? stream.width() : stream.height(),
                codec,
                MIME_TYPES_BY_CODEC.getOrDefault(codec, fallbackMimeType),
                response.format() == null ? null : response.format().format_name());
    }

    /**
     * Builds an ffprobe command that reads only the first frame, which carries the EXIF display matrix.
     *
     * @param localFile local image file
     * @return command arguments passed to {@link ProcessBuilder}
     */
    private List<String> buildCommand(Path localFile) {
        return List.of(
                properties.getFfprobePath(),
                "-v", "error",
                "-print_format", "json",
                "-select_streams", "v:0",
                "-read_intervals", "%+#1",
                "-show_streams",
                "-show_frames",
                "-show_format",
                localFile.toString());
    }

    /**
     * Returns the display-matrix rotation of the first frame, or zero when there is none.
     *
     * @param response parsed ffprobe output
     * @return rotation in degrees
     */
    private double resolveRotation(FfprobeResponse response) {
        if (response.frames() == null || response.frames().isEmpty()) {
            return 0;
        }
        List<FfprobeSideData> sideData = response.frames().getFirst().side_data_list();
        if (sideData == null) {
            return 0;
        }
        return sideData.stream()
                .filter(data -> data.rotation() != null)
                .mapToDouble(FfprobeSideData::rotation)
                .findFirst()
                .orElse(0);
    }

    /**
     * Builds the typed exception used for every probe failure.
     *
     * @param message failure description
     * @param cause underlying error, or {@code null}
     * @return exception to throw
     */
    private ImageProcessingException failure(String message, Throwable cause) {
        return new ImageProcessingException(MediaProcessingFailureReason.IMAGE_METADATA_EXTRACTION_FAILED, message, cause);
    }

    /**
     * Minimal ffprobe response model.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record FfprobeResponse(List<FfprobeStream> streams, List<FfprobeFrame> frames, FfprobeFormat format) {
    }

    /**
     * Minimal ffprobe stream model.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record FfprobeStream(String codec_name, Integer width, Integer height) {
    }

    /**
     * Minimal ffprobe frame model.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record FfprobeFrame(List<FfprobeSideData> side_data_list) {
    }

    /**
     * Minimal ffprobe frame side-data model; only the display-matrix entry has a rotation.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record FfprobeSideData(Double rotation) {
    }

    /**
     * Minimal ffprobe container model.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record FfprobeFormat(String format_name) {
    }
}
