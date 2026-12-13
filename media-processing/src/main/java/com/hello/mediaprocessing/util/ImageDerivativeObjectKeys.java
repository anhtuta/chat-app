package com.hello.mediaprocessing.util;

/**
 * Derives object-storage keys for image thumbnails and previews next to the original upload.
 */
public final class ImageDerivativeObjectKeys {

    private ImageDerivativeObjectKeys() {
    }

    /**
     * Builds the sibling key of the grid thumbnail.
     *
     * @param sourceObjectKey original object key from the processing job
     * @return object key ending in {@code .thumbnail.jpg}
     */
    public static String thumbnail(String sourceObjectKey) {
        return derive(sourceObjectKey, ".thumbnail.jpg");
    }

    /**
     * Builds the sibling key of the in-bubble preview.
     *
     * @param sourceObjectKey original object key from the processing job
     * @return object key ending in {@code .preview.jpg}
     */
    public static String preview(String sourceObjectKey) {
        return derive(sourceObjectKey, ".preview.jpg");
    }

    /**
     * Replaces the file extension of the source key with the given suffix.
     *
     * @param sourceObjectKey original object key
     * @param suffix derivative suffix including the extension
     * @return derived object key in the same directory
     */
    private static String derive(String sourceObjectKey, String suffix) {
        if (sourceObjectKey == null || sourceObjectKey.isBlank()) {
            return "image" + suffix;
        }
        int slash = sourceObjectKey.lastIndexOf('/');
        String directory = slash < 0 ? "" : sourceObjectKey.substring(0, slash + 1);
        String fileName = slash < 0 ? sourceObjectKey : sourceObjectKey.substring(slash + 1);
        int dot = fileName.lastIndexOf('.');
        String stem = dot <= 0 ? fileName : fileName.substring(0, dot);
        if (stem.isBlank()) {
            stem = "image";
        }
        return directory + stem + suffix;
    }
}
