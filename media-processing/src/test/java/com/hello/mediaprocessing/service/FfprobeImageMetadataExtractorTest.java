package com.hello.mediaprocessing.service;

import com.hello.mediaprocessing.config.MediaProcessingImageDerivativeProperties;
import com.hello.mediaprocessing.exception.ImageProcessingException;
import com.hello.mediaprocessing.model.ImageMetadata;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Covers ffprobe JSON mapping for images, including EXIF rotation.
 */
class FfprobeImageMetadataExtractorTest {

    private final FfprobeImageMetadataExtractor extractor =
            new FfprobeImageMetadataExtractor(new MediaProcessingImageDerivativeProperties());

    /**
     * Verifies that a -90° display matrix swaps the stored landscape size into the portrait display size.
     */
    @Test
    void parseProbeOutput_quarterTurnRotation_swapsWidthAndHeight() {
        String json = """
                {"streams":[{"codec_name":"mjpeg","width":400,"height":200}],
                 "frames":[{"side_data_list":[{"side_data_type":"3x3 displaymatrix","rotation":-90}]}],
                 "format":{"format_name":"jpeg_pipe"}}
                """;

        ImageMetadata metadata = extractor.parseProbeOutput(json, "image/jpeg");

        assertThat(metadata.width()).isEqualTo(200);
        assertThat(metadata.height()).isEqualTo(400);
        assertThat(metadata.codec()).isEqualTo("mjpeg");
        assertThat(metadata.detectedMimeType()).isEqualTo("image/jpeg");
        assertThat(metadata.containerFormat()).isEqualTo("jpeg_pipe");
    }

    /**
     * Verifies that a 180° rotation and an image without side data keep the stored size.
     */
    @Test
    void parseProbeOutput_noQuarterTurn_keepsStoredSize() {
        String rotated = """
                {"streams":[{"codec_name":"mjpeg","width":400,"height":200}],
                 "frames":[{"side_data_list":[{"rotation":180}]}]}
                """;
        String plain = """
                {"streams":[{"codec_name":"png","width":300,"height":150}],"frames":[{}]}
                """;

        assertThat(extractor.parseProbeOutput(rotated, "image/jpeg").width()).isEqualTo(400);
        ImageMetadata png = extractor.parseProbeOutput(plain, "application/octet-stream");
        assertThat(png.width()).isEqualTo(300);
        assertThat(png.detectedMimeType()).isEqualTo("image/png");
    }

    /**
     * Verifies that an unknown codec falls back to the declared MIME type.
     */
    @Test
    void parseProbeOutput_unknownCodec_usesFallbackMimeType() {
        String json = """
                {"streams":[{"codec_name":"hevc","width":4032,"height":3024}]}
                """;

        assertThat(extractor.parseProbeOutput(json, "image/heic").detectedMimeType()).isEqualTo("image/heic");
    }

    /**
     * Verifies that output without an image stream is reported as a probe failure.
     */
    @Test
    void parseProbeOutput_noStream_throws() {
        assertThatThrownBy(() -> extractor.parseProbeOutput("{\"streams\":[]}", "image/png"))
                .isInstanceOf(ImageProcessingException.class);
    }
}
