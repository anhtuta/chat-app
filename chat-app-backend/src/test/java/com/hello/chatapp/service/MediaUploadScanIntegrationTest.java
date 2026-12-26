package com.hello.chatapp.service;

import com.hello.chatapp.config.MediaStorageConfig;
import com.hello.chatapp.config.OpenInViewConfig;
import com.hello.chatapp.constant.ChatScope;
import com.hello.chatapp.constant.MediaScanStatus;
import com.hello.chatapp.constant.MessageType;
import com.hello.chatapp.constant.UploadSessionStatus;
import com.hello.chatapp.controller.MediaController;
import com.hello.chatapp.dto.MessageResponseMapper;
import com.hello.chatapp.entity.MediaUpload;
import com.hello.chatapp.entity.User;
import com.hello.chatapp.exception.GlobalExceptionHandler;
import com.hello.chatapp.model.SessionUser;
import com.hello.chatapp.repository.MediaUploadRepository;
import com.hello.chatapp.repository.MessageRepository;
import com.hello.chatapp.repository.UserRepository;
import com.hello.chatapp.storage.ObjectStorageProvider;
import com.hello.chatapp.storage.ObjectStorageProviderRegistry;
import com.hello.chatapp.storage.ObjectStorageProviderType;
import com.hello.chatapp.support.FakeClamd;
import com.hello.chatapp.support.IsolatedH2DataSourceSupport;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.amqp.RabbitAutoConfiguration;
import org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration;
import org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.autoconfigure.session.SessionAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.util.List;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Completes uploads over HTTP with a real database and a fake ClamAV daemon, to check that nothing but a clean file
 * becomes a message, that verdicts are stored, and that no database connection waits for a scan (record 33).
 *
 * <p>The code under test commits its own transactions, so each test uses its own upload session.
 */
@SpringBootTest(
        classes = MediaUploadScanIntegrationTest.TestApp.class,
        properties = "chat.media.malware-scan.timeout=500ms")
@AutoConfigureMockMvc(addFilters = false)
@DirtiesContext
class MediaUploadScanIntegrationTest {

    private static final FakeClamd clamd = new FakeClamd();
    private static final long FILE_SIZE = 20L * 1024 * 1024;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private HikariDataSource dataSource;

    @Autowired
    private MediaUploadRepository mediaUploadRepository;

    @Autowired
    private MessageRepository messageRepository;

    @Autowired
    private UserRepository userRepository;

    @MockitoBean
    private ObjectStorageProviderRegistry storageRegistry;

    @MockitoBean
    private GroupAuthorizationService groupAuthorizationService;

    @MockitoBean
    private MediaProcessingService mediaProcessingService;

    @MockitoBean
    private RealtimeMessageDeliveryService realtimeMessageDeliveryService;

    private final ObjectStorageProvider storage = mock(ObjectStorageProvider.class);
    private User user;
    private MediaUpload upload;
    private long messagesBefore;

    /**
     * Gives the context its own database and points the scanner at the fake daemon.
     */
    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        IsolatedH2DataSourceSupport.register(registry, MediaUploadScanIntegrationTest.class);
        registry.add("chat.media.malware-scan.port", clamd::port);
    }

    /**
     * Preconditions of every test: user A uploaded a file in parts, and is about to complete it.
     */
    @BeforeEach
    void uploadFile() {
        clamd.reset();
        when(storageRegistry.getProvider(any())).thenReturn(storage);
        when(storage.getObjectSize(anyString())).thenReturn(OptionalLong.of(FILE_SIZE));
        when(storage.openObject(anyString())).thenAnswer(invocation -> new ByteArrayInputStream(new byte[1000]));
        user = userRepository.save(new User("user-" + UUID.randomUUID(), "secret", "User A"));
        upload = mediaUploadRepository.save(newUpload());
        messagesBefore = messageRepository.count();
    }

    /**
     * MED-061: the scan is slow, so the request holds no database connection while it runs.
     */
    @Test
    void med061_noDatabaseConnectionIsHeldDuringAScan() throws Exception {
        List<Integer> connectionsDuringScan = new CopyOnWriteArrayList<>();
        clamd.duringScan(() ->
                connectionsDuringScan.add(dataSource.getHikariPoolMXBean().getActiveConnections()));

        // Step 1. Complete the upload. Expected: the message is created, and no connection was in use meanwhile.
        assertThat(complete()).isEqualTo(200);
        assertThat(connectionsDuringScan).containsExactly(0);
    }

    /**
     * Not a matrix row: a clean file becomes a message, and its verdict is stored.
     */
    @Test
    void complete_cleanFile_createsMessageAndStoresVerdict() throws Exception {
        assertThat(complete()).isEqualTo(200);

        assertThat(messageRepository.count()).isEqualTo(messagesBefore + 1);
        MediaUpload stored = reload();
        assertThat(stored.getScanStatus()).isEqualTo(MediaScanStatus.SCAN_PASSED);
        assertThat(stored.getScannedAt()).isNotNull();
        assertThat(messageRepository.findWithMediaById(stored.getMessageId()).orElseThrow().getAttachments())
                .allSatisfy(media -> assertThat(media.getScanStatus()).isEqualTo(MediaScanStatus.SCAN_PASSED));
    }

    /**
     * MED-051 step 1: an infected file is refused and deleted, and the verdict is stored.
     */
    @Test
    void med051_infectedFile_isRefusedAndDeleted() throws Exception {
        clamd.replyWith(FakeClamd.INFECTED);

        // Step 1. Complete the upload. Expected: 400, no message, the file is deleted, the malware is recorded.
        assertThat(complete()).isEqualTo(400);
        assertNoMessage();
        verify(storage).deleteObject(upload.getObjectKey());
        MediaUpload stored = reload();
        assertThat(stored.getScanStatus()).isEqualTo(MediaScanStatus.SCAN_BLOCKED);
        assertThat(stored.getScanDetail()).isEqualTo("Test-Malware");
    }

    /**
     * MED-051 step 2: an infected upload stays refused, even if a later scan would pass.
     */
    @Test
    void med051_completeInfectedFileAgain_isRefusedWithoutAScan() throws Exception {
        clamd.replyWith(FakeClamd.INFECTED);
        complete();
        clamd.reset();

        // Step 2. Complete it again. Expected: 400 again, no message, no new scan.
        assertThat(complete()).isEqualTo(400);
        assertNoMessage();
        assertThat(clamd.scannedFiles()).isEmpty();
    }

    /**
     * MED-062 step 1: without a verdict there is no message, and the file stays for a retry.
     */
    @Test
    void med062_scannerError_isRefusedAndKeepsTheFile() throws Exception {
        // Precondition: the scanner cannot scan.
        clamd.replyWith("Can't allocate memory ERROR");

        // Step 1. Complete the upload. Expected: 503, no message, the file stays, the failure is recorded.
        assertThat(complete()).isEqualTo(503);
        assertNoMessage();
        verify(storage, never()).deleteObject(anyString());
        assertThat(reload().getScanStatus()).isEqualTo(MediaScanStatus.SCAN_FAILED);
    }

    /**
     * MED-062 step 2: a scanner that does not answer in time gives no message either.
     */
    @Test
    void med062_scannerTimeout_isRefused() throws Exception {
        // Precondition: the scanner never answers.
        clamd.replyWith(null);

        // Step 2. Complete the upload. Expected: 503, no message, the failure is recorded.
        assertThat(complete()).isEqualTo(503);
        assertNoMessage();
        assertThat(reload().getScanStatus()).isEqualTo(MediaScanStatus.SCAN_FAILED);
    }

    /**
     * MED-062 step 3: once the scanner is back, a retry succeeds without assembling the parts a second time, which
     * storage would refuse.
     */
    @Test
    void med062_retryAfterScannerIsBack_createsMessage() throws Exception {
        clamd.replyWith("Can't allocate memory ERROR");
        complete();
        clamd.reset();

        // Step 3. Complete it again. Expected: the message is created.
        assertThat(complete()).isEqualTo(200);
        assertThat(messageRepository.count()).isEqualTo(messagesBefore + 1);
        verify(storage, times(1)).completeMultipartUpload(eq(upload.getObjectKey()), anyString(), any());
    }

    /**
     * MED-063 step 1: a scanner error does not refuse a file that a simultaneous completion found clean.
     */
    @Test
    void med063_scannerErrorAfterStoredPass_createsMessage() throws Exception {
        // Precondition: another completion stores its verdict during this scan.
        clamd.duringScan(() -> storeVerdict(MediaScanStatus.SCAN_PASSED));
        clamd.replyWith("Can't allocate memory ERROR");

        // Step 1. Complete the upload. Expected: the message is created, and the stored verdict stays.
        assertThat(complete()).isEqualTo(200);
        assertThat(messageRepository.count()).isEqualTo(messagesBefore + 1);
        assertThat(reload().getScanStatus()).isEqualTo(MediaScanStatus.SCAN_PASSED);
    }

    /**
     * MED-063 step 2: a late malware result does not delete a file that already passed.
     */
    @Test
    void med063_malwareResultAfterStoredPass_keepsTheFile() throws Exception {
        clamd.duringScan(() -> storeVerdict(MediaScanStatus.SCAN_PASSED));
        clamd.replyWith(FakeClamd.INFECTED);

        // Step 2. Complete the upload. Expected: the message is created and its file stays.
        assertThat(complete()).isEqualTo(200);
        verify(storage, never()).deleteObject(anyString());
    }

    /**
     * MED-063 step 3: a scanner error does not hide that a simultaneous completion found malware.
     */
    @Test
    void med063_scannerErrorAfterStoredBlock_isRefused() throws Exception {
        clamd.duringScan(() -> storeVerdict(MediaScanStatus.SCAN_BLOCKED));
        clamd.replyWith("Can't allocate memory ERROR");

        // Step 3. Complete the upload. Expected: 400 instead of 503, and no message.
        assertThat(complete()).isEqualTo(400);
        assertNoMessage();
    }

    /**
     * Stores a verdict as a simultaneous completion of the same session would.
     */
    private void storeVerdict(MediaScanStatus verdict) {
        MediaUpload stored = reload();
        stored.setScanStatus(verdict);
        mediaUploadRepository.save(stored);
    }

    /**
     * Sends the completion request as user A and returns the HTTP status.
     */
    private int complete() throws Exception {
        String body = """
                {"attachments": [{"attachmentId": "%s", "parts": [{"partNumber": 1, "etag": "etag-1"}]}]}
                """.formatted(upload.getUploadId());
        return mockMvc.perform(post("/api/media/messages/upload-sessions/{id}/complete", upload.getUploadSessionId())
                        .sessionAttr(SessionUser.ATTRIBUTE, SessionUser.of(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andReturn().getResponse().getStatus();
    }

    private void assertNoMessage() {
        assertThat(messageRepository.count()).isEqualTo(messagesBefore);
        verify(realtimeMessageDeliveryService, never()).publishToPublic(any());
    }

    private MediaUpload reload() {
        return mediaUploadRepository.findByUploadId(upload.getUploadId()).orElseThrow();
    }

    /**
     * Builds a public audio upload whose parts are uploaded but not assembled yet.
     */
    private MediaUpload newUpload() {
        MediaUpload newUpload = new MediaUpload();
        newUpload.setUploadId(UUID.randomUUID().toString());
        newUpload.setUploadSessionId(UUID.randomUUID().toString());
        newUpload.setUser(user);
        newUpload.setChatScope(ChatScope.PUBLIC);
        newUpload.setRequestedMessageType(MessageType.AUDIO);
        newUpload.setRequestedFilename("song.mp3");
        newUpload.setRequestedSizeBytes(FILE_SIZE);
        newUpload.setRequestedMimeType("audio/mpeg");
        newUpload.setStorageProvider(ObjectStorageProviderType.S3);
        newUpload.setBucket("chat-media");
        newUpload.setObjectKey("media/" + newUpload.getUploadId());
        newUpload.setMultipartUploadId("provider-upload-id");
        newUpload.setStatus(UploadSessionStatus.UPLOAD_IN_PROGRESS);
        newUpload.setExpiresAt(Instant.now().plusSeconds(600));
        return newUpload;
    }

    /**
     * The upload endpoint with its database, without RabbitMQ and Redis.
     */
    @Configuration
    @EnableAutoConfiguration(exclude = {
            RabbitAutoConfiguration.class,
            RedisAutoConfiguration.class,
            RedisRepositoriesAutoConfiguration.class,
            SessionAutoConfiguration.class
    })
    @EntityScan("com.hello.chatapp.entity")
    @EnableJpaRepositories("com.hello.chatapp.repository")
    @Import({
            MediaController.class,
            CurrentUserService.class,
            GlobalExceptionHandler.class,
            MediaUploadSessionService.class,
            ClamAvMalwareScanService.class,
            MessageService.class,
            MessageResponseMapper.class,
            MediaStorageConfig.class,
            OpenInViewConfig.class
    })
    static class TestApp {
    }
}
