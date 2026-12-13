package com.hello.mediaprocessing.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.hello.mediaprocessing.config.MediaProcessingStorageProperties;
import com.hello.mediaprocessing.constant.MediaProcessingFailureReason;
import com.hello.mediaprocessing.model.ObjectStorageDownloadResult;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import software.amazon.awssdk.services.s3.S3Client;

/**
 * Exercises the downloader and uploader against a minimal HTTP storage stub.
 */
class S3ObjectStorageTransferTest {

    private static final byte[] CONTENT = "video-bytes".getBytes(StandardCharsets.UTF_8);

    @TempDir
    private Path workspace;

    private final MediaProcessingStorageProperties storageProperties = new MediaProcessingStorageProperties();
    private HttpServer server;
    private S3Client s3Client;
    private volatile String uploadedPath;
    private volatile String uploadedContentType;
    private volatile byte[] uploadedBytes;

    /** Starts a stub that serves one object, accepts uploads and denies one key. */
    @BeforeEach
    void startStorage() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::handle);
        server.start();
        storageProperties.setLocalDevelopment(true);
        storageProperties.getMinio().setEndpoint("http://127.0.0.1:" + server.getAddress().getPort());
        s3Client = new ObjectStorageClientFactory().s3Client(storageProperties);
    }

    /** Closes the client and stub. */
    @AfterEach
    void stopStorage() {
        s3Client.close();
        server.stop(0);
    }

    /** A download writes the object to disk and reports its metadata with an unquoted ETag. */
    @Test
    void download_existingObject_writesFileAndReturnsMetadata() throws IOException {
        Path target = workspace.resolve("source.mp4");

        ObjectStorageDownloadResult result = downloader().download("media", "source.mp4", target);

        assertThat(Files.readAllBytes(target)).isEqualTo(CONTENT);
        assertThat(result).isEqualTo(new ObjectStorageDownloadResult(CONTENT.length, "video/mp4", "abc"));
    }

    /** A missing object is reported as a missing source. */
    @Test
    void download_missingObject_failsAsSourceMissing() {
        assertDownloadFails("missing.mp4", MediaProcessingFailureReason.SOURCE_MISSING);
    }

    /** A refused request is reported as an unreadable source. */
    @Test
    void download_deniedObject_failsAsSourceUnreadable() {
        assertDownloadFails("denied.mp4", MediaProcessingFailureReason.SOURCE_UNREADABLE);
    }

    /** An upload sends the file bytes unchanged, with its content type, to the path-style address. */
    @Test
    void upload_localFile_sendsBytesAndContentType() throws IOException {
        Path source = Files.write(workspace.resolve("poster.jpg"), CONTENT);

        new S3ObjectStorageUploader(storageProperties, s3Client).upload("media", "poster.jpg", source, "image/jpeg");

        assertThat(uploadedPath).isEqualTo("/media/poster.jpg");
        assertThat(uploadedContentType).isEqualTo("image/jpeg");
        assertThat(uploadedBytes).isEqualTo(CONTENT);
    }

    /** Builds a downloader against the stub. */
    private S3ObjectStorageDownloader downloader() {
        return new S3ObjectStorageDownloader(storageProperties, s3Client);
    }

    /** Asserts that downloading the key fails with the given reason. */
    private void assertDownloadFails(String objectKey, MediaProcessingFailureReason reason) {
        assertThatThrownBy(() -> downloader().download("media", objectKey, workspace.resolve(objectKey)))
                .isInstanceOfSatisfying(
                        ObjectStorageDownloadException.class,
                        e -> assertThat(e.getFailureReason()).isEqualTo(reason));
    }

    /** Answers one storage request. */
    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            String path = exchange.getRequestURI().getPath();
            String method = exchange.getRequestMethod();
            if ("PUT".equals(method)) {
                uploadedPath = path;
                uploadedContentType = exchange.getRequestHeaders().getFirst("Content-Type");
                uploadedBytes = exchange.getRequestBody().readAllBytes();
                exchange.sendResponseHeaders(200, -1);
            } else if (path.endsWith("/source.mp4")) {
                exchange.getResponseHeaders().set("Content-Type", "video/mp4");
                exchange.getResponseHeaders().set("ETag", "\"abc\"");
                if ("HEAD".equals(method)) {
                    exchange.getResponseHeaders().set("Content-Length", String.valueOf(CONTENT.length));
                    exchange.sendResponseHeaders(200, -1);
                } else {
                    exchange.sendResponseHeaders(200, CONTENT.length);
                    exchange.getResponseBody().write(CONTENT);
                }
            } else {
                exchange.sendResponseHeaders(path.endsWith("/missing.mp4") ? 404 : 403, -1);
            }
        }
    }
}
