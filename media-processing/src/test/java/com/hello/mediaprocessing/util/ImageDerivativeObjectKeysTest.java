package com.hello.mediaprocessing.util;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Covers sibling key derivation for image thumbnails and previews.
 */
class ImageDerivativeObjectKeysTest {

    /**
     * Verifies that the extension is replaced and the directory kept.
     */
    @Test
    void derive_replacesExtensionInSameDirectory() {
        assertThat(ImageDerivativeObjectKeys.thumbnail("media/7/image/photo.png"))
                .isEqualTo("media/7/image/photo.thumbnail.jpg");
        assertThat(ImageDerivativeObjectKeys.preview("media/7/image/photo.png"))
                .isEqualTo("media/7/image/photo.preview.jpg");
    }

    /**
     * Verifies keys without an extension or directory.
     */
    @Test
    void derive_keyWithoutExtension_appendsSuffix() {
        assertThat(ImageDerivativeObjectKeys.preview("photo")).isEqualTo("photo.preview.jpg");
    }
}
