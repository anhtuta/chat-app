package com.hello.mediaprocessing.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Runs the short ffprobe/ffmpeg commands of the image pipeline with a timeout, draining both output streams.
 */
final class ImageCommandRunner {

    private static final Duration READER_JOIN_GRACE = Duration.ofSeconds(2);

    private ImageCommandRunner() {
    }

    /**
     * Runs the command and waits for it to exit.
     *
     * @param command command arguments passed to {@link ProcessBuilder}
     * @param timeout maximum time the process may run
     * @return exit code and captured output
     * @throws IOException when the process cannot be started
     * @throws InterruptedException when the worker thread is interrupted while waiting; the process is killed first
     * @throws TimeoutException when the process does not exit in time; the process is killed first
     */
    static Output run(List<String> command, Duration timeout)
            throws IOException, InterruptedException, TimeoutException {
        Process process = new ProcessBuilder(command).start();
        CompletableFuture<String> stdout = CompletableFuture.supplyAsync(() -> read(process.getInputStream()));
        CompletableFuture<String> stderr = CompletableFuture.supplyAsync(() -> read(process.getErrorStream()));
        boolean exited;
        try {
            exited = process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            process.destroyForcibly();
            stdout.cancel(true);
            stderr.cancel(true);
            throw e;
        }
        if (!exited) {
            process.destroyForcibly();
            stdout.cancel(true);
            stderr.cancel(true);
            throw new TimeoutException(command.getFirst() + " timed out after " + timeout.toSeconds() + "s");
        }
        return new Output(process.exitValue(), await(stdout), await(stderr));
    }

    /**
     * Reads a process stream to completion.
     *
     * @param inputStream process stream to drain
     * @return captured stream contents
     */
    private static String read(InputStream inputStream) {
        try {
            return new String(inputStream.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Waits briefly for a reader task of a process that has already exited.
     *
     * @param reader task draining a process stream
     * @return captured contents, or an empty string when unavailable
     * @throws InterruptedException when the worker thread is interrupted while waiting
     */
    private static String await(CompletableFuture<String> reader) throws InterruptedException {
        try {
            return reader.get(READER_JOIN_GRACE.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            reader.cancel(true);
            throw e;
        } catch (Exception e) {
            reader.cancel(true);
            return "";
        }
    }

    /**
     * Exit code and captured output of one command.
     */
    record Output(int exitCode, String stdout, String stderr) {
    }
}
