package com.hello.mediaprocessing.service;

import com.hello.mediaprocessing.config.MediaProcessingImageDerivativeProperties;
import com.hello.mediaprocessing.model.ImageMetadata;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assumptions.assumeThat;

/**
 * Covers skip rules and command construction of the image resize, plus one real ffmpeg run for EXIF rotation.
 */
class FfmpegImageDerivativeGeneratorTest {

    private final MediaProcessingImageDerivativeProperties properties = new MediaProcessingImageDerivativeProperties();
    private final FfmpegImageDerivativeGenerator generator = new FfmpegImageDerivativeGenerator(properties);

    /**
     * Verifies that an image already within the size limit is never upscaled.
     */
    @Test
    void generate_sourceFitsMaxEdge_skipsWithoutRunningFfmpeg() {
        Optional<Path> result = generator.generate(
                Path.of("/tmp/in.jpg"),
                Path.of("/tmp/out.jpg"),
                new ImageMetadata(320, 200, "mjpeg", "image/jpeg", "jpeg_pipe"),
                320);

        assertThat(result).isEmpty();
    }

    /**
     * Verifies that the command scales the longest edge to the limit, flattens onto white, and keeps autorotation.
     */
    @Test
    void buildCommand_portraitSource_scalesLongestEdgeOntoWhiteCanvas() {
        List<String> command = generator.buildCommand(
                Path.of("/tmp/in.png"),
                Path.of("/tmp/out.jpg"),
                new ImageMetadata(3000, 4000, "png", "image/png", "png_pipe"),
                320);

        assertThat(command).containsSequence("-i", "color=c=white:s=240x320");
        assertThat(command).contains("[0:v]scale=240:320,format=rgba[fg];[1:v][fg]overlay=format=auto,format=yuvj420p");
        assertThat(command).containsSequence("-frames:v", "1");
        assertThat(command).doesNotContain("-noautorotate");
        assertThat(command.getLast()).isEqualTo("/tmp/out.jpg");
    }

    /**
     * Runs real ffprobe and ffmpeg on a landscape JPEG tagged {@code Orientation=6}: the probe must report the
     * portrait display size and the derivative must be portrait. Skipped when ffmpeg is not installed.
     *
     * @param workspace temporary directory for the fixture and output
     * @throws Exception when the fixture cannot be created
     */
    @Test
    void generate_exifRotatedJpeg_writesPortraitDerivative(@TempDir Path workspace) throws Exception {
        assumeThat(isOnPath("ffmpeg") && isOnPath("ffprobe")).as("ffmpeg and ffprobe on PATH").isTrue();
        Path plain = workspace.resolve("plain.jpg");
        Path rotated = workspace.resolve("rotated.jpg");
        run(List.of("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "color=red:s=400x200",
                "-frames:v", "1", plain.toString()));
        Files.write(rotated, withOrientation6(Files.readAllBytes(plain)));
        FfprobeImageMetadataExtractor extractor = new FfprobeImageMetadataExtractor(properties);

        ImageMetadata source = extractor.extract(rotated, "image/jpeg");
        Optional<Path> derivative = generator.generate(rotated, workspace.resolve("out.jpg"), source, 100);

        assertThat(source.width()).isEqualTo(200);
        assertThat(source.height()).isEqualTo(400);
        assertThat(derivative).isPresent();
        ImageMetadata output = extractor.extract(derivative.get(), "image/jpeg");
        assertThat(output.width()).isEqualTo(50);
        assertThat(output.height()).isEqualTo(100);
    }

    /**
     * Inserts an EXIF APP1 segment with {@code Orientation=6} (rotate 90° clockwise) right after the JPEG SOI marker.
     *
     * @param jpeg JPEG bytes without EXIF
     * @return JPEG bytes with the orientation tag
     */
    private static byte[] withOrientation6(byte[] jpeg) throws IOException {
        ByteBuffer tiff = ByteBuffer.allocate(26);
        tiff.put(new byte[] {'M', 'M', 0, 0x2a}).putInt(8).putShort((short) 1);
        tiff.putShort((short) 0x0112).putShort((short) 3).putInt(1).putShort((short) 6).putShort((short) 0);
        tiff.putInt(0);
        byte[] exifHeader = {'E', 'x', 'i', 'f', 0, 0};
        int segmentLength = 2 + exifHeader.length + tiff.capacity();

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(jpeg, 0, 2);
        out.write(new byte[] {(byte) 0xff, (byte) 0xe1, (byte) (segmentLength >> 8), (byte) segmentLength});
        out.write(exifHeader);
        out.write(tiff.array());
        out.write(jpeg, 2, jpeg.length - 2);
        return out.toByteArray();
    }

    /**
     * Returns whether a binary can be started from PATH.
     *
     * @param binary executable name
     * @return {@code true} when {@code binary -version} exits successfully
     */
    private static boolean isOnPath(String binary) {
        try {
            run(List.of(binary, "-version"));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Runs a command and fails when it does not exit successfully within 30 seconds.
     *
     * @param command command arguments
     */
    private static void run(List<String> command) throws IOException, InterruptedException {
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        process.getInputStream().transferTo(OutputStream.nullOutputStream());
        if (!process.waitFor(30, TimeUnit.SECONDS) || process.exitValue() != 0) {
            process.destroyForcibly();
            throw new IOException("Command failed: " + command);
        }
    }
}
