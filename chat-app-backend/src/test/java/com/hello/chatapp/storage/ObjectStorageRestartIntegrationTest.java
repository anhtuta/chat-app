package com.hello.chatapp.storage;

import com.hello.chatapp.support.DockerAvailability;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CompletedPart;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies that data held by the pinned RustFS image survives a restart of the
 * storage process. The suite skips when Docker is not available.
 *
 * <p>A killed process is not a power failure: writes still in the host page cache
 * survive, so this does not prove that acknowledged data reached the disk.</p>
 */
@Tag("docker")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ObjectStorageRestartIntegrationTest {

    private static final String ACCESS_KEY = "rustfslocal";
    private static final String SECRET_KEY = "rustfslocalsecret";
    private static final String CONTAINER_NAME = "chat-app-storage-restart-test";
    private static final String STORAGE_IMAGE =
            "rustfs/rustfs@sha256:1803faef57627e2d9c2e7d89d655d712ddded5389040054987163043fecb6a3c";

    private final HttpClient httpClient = HttpClient.newHttpClient();
    private boolean dockerAvailable;
    private S3Client client;

    /**
     * Starts a container without {@code --rm}, so its data outlives a stopped or killed process.
     */
    @BeforeAll
    void startStorage() throws Exception {
        Assumptions.assumeTrue(DockerAvailability.isAvailable(), "Docker is required for the storage restart suite");
        dockerAvailable = true;
        removeContainerIfPresent();
        runCommand(List.of(
                "docker", "run", "-d",
                "--name", CONTAINER_NAME,
                "-p", "127.0.0.1::9000",
                "-e", "RUSTFS_ACCESS_KEY=" + ACCESS_KEY,
                "-e", "RUSTFS_SECRET_KEY=" + SECRET_KEY,
                "-e", "RUSTFS_ADDRESS=:9000",
                STORAGE_IMAGE,
                "/data"));
        connect();
    }

    /**
     * Removes the container together with its data volume.
     */
    @AfterAll
    void stopStorage() throws Exception {
        if (!dockerAvailable) {
            return;
        }
        try {
            // Null when startup failed before the client was built.
            if (client != null) {
                client.close();
            }
        } finally {
            removeContainerIfPresent();
        }
    }

    /**
     * Verifies that an upload id and its uploaded parts remain usable after a restart.
     */
    @ParameterizedTest
    @EnumSource(Shutdown.class)
    void multipartUpload_resumesAfterRestartBetweenParts(Shutdown shutdown) throws Exception {
        String bucket = createBucket();
        String key = "videos/multipart.bin";
        byte[] partOne = filledBytes(5 * 1024 * 1024, (byte) 'A');
        byte[] partTwo = filledBytes(1024 * 1024, (byte) 'B');
        String uploadId = client.createMultipartUpload(r -> r.bucket(bucket).key(key).contentType("video/mp4"))
                .uploadId();
        CompletedPart first = uploadPart(bucket, key, uploadId, 1, partOne);

        restart(shutdown);

        CompletedPart second = uploadPart(bucket, key, uploadId, 2, partTwo);
        client.completeMultipartUpload(r -> r.bucket(bucket).key(key).uploadId(uploadId)
                .multipartUpload(upload -> upload.parts(first, second)));

        byte[] expected = Arrays.copyOf(partOne, partOne.length + partTwo.length);
        System.arraycopy(partTwo, 0, expected, partOne.length, partTwo.length);
        assertThat(inventory(bucket))
                .containsExactly(Map.entry(key, new StoredObject(expected.length, "video/mp4", sha256(expected))));
    }

    /**
     * Verifies that object keys, sizes, content types and content hashes are unchanged by a restart.
     */
    @ParameterizedTest
    @EnumSource(Shutdown.class)
    void storedObjects_areUnchangedAfterRestart(Shutdown shutdown) throws Exception {
        String bucket = createBucket();
        // A small object and a large one, since a server may store them differently.
        putObject(bucket, "images/small.png", "image/png", filledBytes(512, (byte) 'S'));
        putObject(bucket, "files/large.bin", "application/octet-stream", filledBytes(2 * 1024 * 1024, (byte) 'L'));

        String uploadId = client.createMultipartUpload(r -> r.bucket(bucket).key("videos/done.mp4")
                .contentType("video/mp4")).uploadId();
        CompletedPart part = uploadPart(bucket, "videos/done.mp4", uploadId, 1,
                filledBytes(5 * 1024 * 1024, (byte) 'V'));
        client.completeMultipartUpload(r -> r.bucket(bucket).key("videos/done.mp4").uploadId(uploadId)
                .multipartUpload(upload -> upload.parts(part)));
        Map<String, StoredObject> before = inventory(bucket);
        assertThat(before).hasSize(3);

        restart(shutdown);

        assertThat(inventory(bucket)).isEqualTo(before);
    }

    /**
     * Builds a client for the current host port, which Docker may reassign on each start.
     */
    private void connect() throws Exception {
        String mapping = runCommand(List.of("docker", "port", CONTAINER_NAME, "9000/tcp")).trim();
        String endpoint = "http://127.0.0.1:" + mapping.substring(mapping.lastIndexOf(':') + 1);
        awaitHealth(endpoint);
        client = S3Client.builder()
                .endpointOverride(URI.create(endpoint))
                .region(Region.US_EAST_1)
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(ACCESS_KEY, SECRET_KEY)))
                .forcePathStyle(true)
                .build();
    }

    /**
     * Takes the storage process down, confirms it is down, and starts it again.
     */
    private void restart(Shutdown shutdown) throws Exception {
        client.close();
        runCommand(List.of("docker", shutdown.dockerCommand, CONTAINER_NAME));
        assertThat(runCommand(List.of("docker", "inspect", "-f", "{{.State.Running}}", CONTAINER_NAME)).trim())
                .isEqualTo("false");
        runCommand(List.of("docker", "start", CONTAINER_NAME));
        connect();
    }

    private String createBucket() {
        String bucket = "restart-" + UUID.randomUUID();
        client.createBucket(r -> r.bucket(bucket));
        return bucket;
    }

    private void putObject(String bucket, String key, String contentType, byte[] body) {
        client.putObject(r -> r.bucket(bucket).key(key).contentType(contentType), RequestBody.fromBytes(body));
    }

    private CompletedPart uploadPart(String bucket, String key, String uploadId, int partNumber, byte[] body) {
        String eTag = client.uploadPart(r -> r.bucket(bucket).key(key).uploadId(uploadId).partNumber(partNumber),
                RequestBody.fromBytes(body)).eTag();
        return CompletedPart.builder().partNumber(partNumber).eTag(eTag).build();
    }

    /**
     * Downloads every object in the bucket and describes it by what was actually read back.
     */
    private Map<String, StoredObject> inventory(String bucket) {
        Map<String, StoredObject> objects = new TreeMap<>();
        client.listObjectsV2Paginator(r -> r.bucket(bucket)).contents().forEach(listed -> {
            var response = client.getObjectAsBytes(r -> r.bucket(bucket).key(listed.key()));
            byte[] body = response.asByteArray();
            objects.put(listed.key(), new StoredObject(body.length, response.response().contentType(), sha256(body)));
        });
        return objects;
    }

    private byte[] filledBytes(int length, byte value) {
        byte[] bytes = new byte[length];
        Arrays.fill(bytes, value);
        return bytes;
    }

    private String sha256(byte[] body) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(body));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Polls the liveness endpoint until the server accepts requests.
     */
    private void awaitHealth(String endpoint) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(endpoint + "/health"))
                .timeout(Duration.ofSeconds(3))
                .build();
        Instant deadline = Instant.now().plusSeconds(30);
        while (Instant.now().isBefore(deadline)) {
            try {
                if (httpClient.send(request, HttpResponse.BodyHandlers.discarding()).statusCode() == 200) {
                    return;
                }
            } catch (Exception ignored) {
                // Poll until the timeout window expires.
            }
            Thread.sleep(500);
        }
        throw new IllegalStateException("Timed out waiting for disposable storage health endpoint");
    }

    private void removeContainerIfPresent() throws Exception {
        try {
            runCommand(List.of("docker", "rm", "-f", "-v", CONTAINER_NAME));
        } catch (IllegalStateException ignored) {
            // Container was already absent.
        }
    }

    private String runCommand(List<String> command) throws Exception {
        Process process = new ProcessBuilder(command)
                .redirectErrorStream(true)
                .start();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        process.getInputStream().transferTo(output);
        int exitCode = process.waitFor();
        String text = output.toString(StandardCharsets.UTF_8);
        if (exitCode != 0) {
            throw new IllegalStateException("Command failed (" + String.join(" ", command) + "): " + text);
        }
        return text;
    }

    /**
     * How the storage process is taken down.
     */
    private enum Shutdown {
        GRACEFUL("stop"),
        KILLED("kill");

        private final String dockerCommand;

        Shutdown(String dockerCommand) {
            this.dockerCommand = dockerCommand;
        }
    }

    /**
     * What one stored object looks like when read back.
     */
    private record StoredObject(long size, String contentType, String sha256) {
    }
}
