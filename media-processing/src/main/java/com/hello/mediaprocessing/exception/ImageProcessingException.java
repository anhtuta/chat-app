package com.hello.mediaprocessing.exception;

import com.hello.mediaprocessing.constant.MediaProcessingFailureReason;

/**
 * Signals that the worker could not probe an image or generate or upload one of its derivatives.
 */
public class ImageProcessingException extends RuntimeException {

    private final MediaProcessingFailureReason failureReason;

    public ImageProcessingException(MediaProcessingFailureReason failureReason, String message) {
        super(message);
        this.failureReason = failureReason;
    }

    public ImageProcessingException(MediaProcessingFailureReason failureReason, String message, Throwable cause) {
        super(message, cause);
        this.failureReason = failureReason;
    }

    /**
     * Returns the categorized reason for the image-processing failure.
     *
     * @return normalized failure reason
     */
    public MediaProcessingFailureReason getFailureReason() {
        return failureReason;
    }
}
