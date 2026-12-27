package com.hello.chatapp.service;

import com.hello.chatapp.config.MediaProcessingIntegrationProperties;
import com.hello.chatapp.config.MediaStorageProperties;
import com.hello.chatapp.constant.ChatScope;
import com.hello.chatapp.constant.GroupPermission;
import com.hello.chatapp.constant.MediaScanStatus;
import com.hello.chatapp.constant.MediaStatus;
import com.hello.chatapp.constant.MessageType;
import com.hello.chatapp.constant.UploadSessionStatus;
import com.hello.chatapp.dto.CompleteMediaAttachmentRequest;
import com.hello.chatapp.dto.CompleteMediaMessageRequest;
import com.hello.chatapp.dto.CompletedMultipartPartRequest;
import com.hello.chatapp.dto.MessageResponse;
import com.hello.chatapp.dto.MessageResponseMapper;
import com.hello.chatapp.dto.RequestMultipartPartUrlsRequest;
import com.hello.chatapp.dto.RequestMultipartPartUrlsResponse;
import com.hello.chatapp.entity.Group;
import com.hello.chatapp.entity.MediaUpload;
import com.hello.chatapp.entity.Message;
import com.hello.chatapp.entity.MessageMedia;
import com.hello.chatapp.entity.User;
import com.hello.chatapp.exception.BadRequestException;
import com.hello.chatapp.exception.ForbiddenException;
import com.hello.chatapp.model.MalwareScanResult;
import com.hello.chatapp.repository.MediaUploadRepository;
import com.hello.chatapp.repository.MessageRepository;
import com.hello.chatapp.storage.ObjectStorageProvider;
import com.hello.chatapp.storage.ObjectStorageProviderRegistry;
import com.hello.chatapp.storage.ObjectStorageProviderType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.List;
import java.util.OptionalLong;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link MediaUploadSessionService} upload-session complete and multipart part-url flows.
 */
@SuppressWarnings("null")
@ExtendWith(MockitoExtension.class)
class MediaUploadSessionServiceTest {

    private static final String UPLOAD_SESSION_ID = "session-1";
    private static final String ATTACHMENT_ID = "attachment-1";
    private static final long MESSAGE_ID = 42L;

    @Mock
    private MediaUploadRepository mediaUploadRepository;

    @Mock
    private MessageRepository messageRepository;

    @Mock
    private GroupAuthorizationService groupAuthorizationService;

    @Mock
    private MediaStorageProperties mediaStorageProperties;

    @Mock
    private ObjectStorageProviderRegistry objectStorageProviderRegistry;

    @Mock
    private MalwareScanService malwareScanService;

    @Mock
    private MessageService messageService;

    @Mock
    private MediaProcessingService mediaProcessingService;

    @Mock
    private MediaProcessingIntegrationProperties mediaProcessingProperties;

    @Mock
    private MessageResponseMapper messageResponseMapper;

    @Mock
    private RealtimeMessageDeliveryService realtimeMessageDeliveryService;

    @Mock
    private ObjectStorageProvider objectStorageProvider;

    /** Runs the callbacks directly, so after-commit work stays registered for the tests to trigger. */
    @Spy
    private TransactionOperations transactionOperations = TransactionOperations.withoutTransaction();

    @InjectMocks
    private MediaUploadSessionService mediaUploadSessionService;

    private User user;

    @BeforeEach
    void setUp() {
        user = new User();
        user.setId(7L);
        user.setUsername("alice");

        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.initSynchronization();
        }
    }

    @AfterEach
    void tearDown() {
        TransactionSynchronizationManager.clear();
    }

    @Test
    void completeUploadSession_videoMessage_publishesAndEnqueuesOnlyAfterCommit() {
        MessageResponse response = stubSuccessfulCompletion(MessageType.VIDEO);

        mediaUploadSessionService.completeUploadSession(
                user,
                UPLOAD_SESSION_ID,
                completionRequest(ATTACHMENT_ID));

        verify(realtimeMessageDeliveryService, never()).publishToPublic(any());
        verify(mediaProcessingService, never()).enqueueProcessing(anyLong());
        // publish + enqueue processing
        assertThat(TransactionSynchronizationManager.getSynchronizations()).hasSize(2);

        triggerAfterCommit();

        verify(realtimeMessageDeliveryService).publishToPublic(response);
        verify(mediaProcessingService).enqueueProcessing(MESSAGE_ID);
    }

    /**
     * Verifies that an image message is published and its processing job enqueued only after commit.
     */
    @Test
    void completeUploadSession_imageMessage_enqueuesProcessingAfterCommit() {
        MessageResponse response = stubSuccessfulCompletion(MessageType.IMAGE);

        mediaUploadSessionService.completeUploadSession(
                user,
                UPLOAD_SESSION_ID,
                completionRequest(ATTACHMENT_ID));

        assertThat(TransactionSynchronizationManager.getSynchronizations()).hasSize(2);
        verify(mediaProcessingService, never()).enqueueProcessing(anyLong());
        triggerAfterCommit();

        verify(realtimeMessageDeliveryService).publishToPublic(response);
        verify(mediaProcessingService).enqueueProcessing(MESSAGE_ID);
    }

    /**
     * Verifies that images wait for the worker when media processing is enabled.
     */
    @Test
    void completeUploadSession_imageMessageWithProcessingEnabled_startsPending() {
        stubSuccessfulCompletion(MessageType.IMAGE);
        when(mediaProcessingProperties.isEnabled()).thenReturn(true);

        mediaUploadSessionService.completeUploadSession(
                user,
                UPLOAD_SESSION_ID,
                completionRequest(ATTACHMENT_ID));

        assertThat(savedPublicMedia()).extracting(MessageMedia::getStatus)
                .containsExactly(MediaStatus.PROCESSING_PENDING);
    }

    /**
     * Verifies that images are ready at once when no worker will process them.
     */
    @Test
    void completeUploadSession_imageMessageWithProcessingDisabled_startsReady() {
        stubSuccessfulCompletion(MessageType.IMAGE);

        mediaUploadSessionService.completeUploadSession(
                user,
                UPLOAD_SESSION_ID,
                completionRequest(ATTACHMENT_ID));

        assertThat(savedPublicMedia()).extracting(MessageMedia::getStatus)
                .containsExactly(MediaStatus.MEDIA_READY);
    }

    /**
     * A rolled-back image upload must neither publish the message nor enqueue processing.
     */
    @Test
    void completeUploadSession_imageMessage_doesNotPublishOrEnqueueOnRollback() {
        stubSuccessfulCompletion(MessageType.IMAGE);

        mediaUploadSessionService.completeUploadSession(
                user,
                UPLOAD_SESSION_ID,
                completionRequest(ATTACHMENT_ID));

        assertThat(TransactionSynchronizationManager.getSynchronizations()).hasSize(2);
        triggerAfterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);

        verify(realtimeMessageDeliveryService, never()).publishToPublic(any());
        verify(mediaProcessingService, never()).enqueueProcessing(anyLong());
    }

    @Test
    void completeUploadSession_audioMessage_publishesAfterCommitWithoutAsyncProcessing() {
        MessageResponse response = stubSuccessfulCompletion(MessageType.AUDIO);

        mediaUploadSessionService.completeUploadSession(
                user,
                UPLOAD_SESSION_ID,
                completionRequest(ATTACHMENT_ID));

        verify(realtimeMessageDeliveryService, never()).publishToPublic(any());
        assertThat(TransactionSynchronizationManager.getSynchronizations()).hasSize(1);
        verify(mediaProcessingService, never()).enqueueProcessing(anyLong());

        triggerAfterCommit();

        verify(realtimeMessageDeliveryService).publishToPublic(response);
        verify(mediaProcessingService, never()).enqueueProcessing(anyLong());
    }

    @Test
    void completeUploadSession_groupMessage_rechecksSendMessagesBeforePersist() {
        Group group = new Group();
        group.setId(100L);
        MessageResponse response = stubSuccessfulGroupCompletion(MessageType.IMAGE, group);

        mediaUploadSessionService.completeUploadSession(
                user,
                UPLOAD_SESSION_ID,
                completionRequest(ATTACHMENT_ID));

        // Once before the scan and once after it.
        verify(groupAuthorizationService, times(2)).requireActivePermission(user, 100L, GroupPermission.SEND_MESSAGES);
        verify(messageService).saveGroupMediaMessage(eq(group), eq(user), eq(MessageType.IMAGE), anyList());

        triggerAfterCommit();

        verify(realtimeMessageDeliveryService).publishToGroup(100L, response);
    }

    @Test
    void completeUploadSession_groupMessage_rejectsWhenSendMessagesRevoked() {
        Group group = new Group();
        group.setId(100L);
        MediaUpload upload = buildUpload(MessageType.IMAGE, ChatScope.GROUP, group);

        when(mediaUploadRepository.findByUploadSessionIdForUpdate(UPLOAD_SESSION_ID))
                .thenReturn(List.of(upload));
        when(groupAuthorizationService.requireActivePermission(user, 100L, GroupPermission.SEND_MESSAGES))
                .thenThrow(new ForbiddenException("You do not have permission to send messages in this group"));

        assertThatThrownBy(() -> mediaUploadSessionService.completeUploadSession(
                        user,
                        UPLOAD_SESSION_ID,
                        completionRequest(ATTACHMENT_ID)))
                .isInstanceOf(ForbiddenException.class);

        verify(messageService, never()).saveGroupMediaMessage(any(), any(), any(), anyList());
        verify(realtimeMessageDeliveryService, never()).publishToGroup(anyLong(), any());
        assertThat(TransactionSynchronizationManager.getSynchronizations()).isEmpty();
    }

    /**
     * Prepare-upload returns and persists one absolute expiry instant for the whole upload session.
     */
    @Test
    void prepareUploadSession_usesInstantExpiryAcrossResponseAndPersistedUpload() {
        Instant before = Instant.now();
        MediaStorageProperties.MaxSize maxSize = new MediaStorageProperties.MaxSize();
        maxSize.setImageBytes(5_000_000L);

        when(mediaStorageProperties.getUploadSessionTtlMinutes()).thenReturn(15);
        when(mediaStorageProperties.getMaxSize()).thenReturn(maxSize);
        when(mediaStorageProperties.getMaxImageCount()).thenReturn(50);
        when(mediaStorageProperties.getRetentionDays()).thenReturn(60);
        when(objectStorageProviderRegistry.getActiveProvider()).thenReturn(objectStorageProvider);
        when(objectStorageProvider.describe()).thenReturn(new com.hello.chatapp.storage.ObjectStorageProviderDescriptor(
                ObjectStorageProviderType.MINIO,
                "media-bucket",
                "us-east-1",
                "http://minio:9000",
                true,
                true));
        when(mediaUploadRepository.save(any(MediaUpload.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = mediaUploadSessionService.prepareUploadSession(
                user,
                new com.hello.chatapp.dto.PrepareMediaMessageRequest(
                        ChatScope.PUBLIC,
                        null,
                        MessageType.IMAGE,
                        List.of(new com.hello.chatapp.dto.PrepareMediaAttachmentRequest("photo.jpg", 1024L, "image/jpeg"))));
        Instant after = Instant.now();

        ArgumentCaptor<MediaUpload> uploadCaptor = ArgumentCaptor.forClass(MediaUpload.class);
        verify(mediaUploadRepository).save(uploadCaptor.capture());

        MediaUpload savedUpload = uploadCaptor.getValue();
        assertThat(savedUpload.getExpiresAt()).isNotNull();
        assertThat(savedUpload.getExpiresAt()).isEqualTo(response.getExpiresAt());
        assertThat(response.getExpiresAt()).isBetween(before.plusSeconds(15 * 60), after.plusSeconds(15 * 60));
        assertThat(response.getAttachments()).singleElement().satisfies(attachment ->
                assertThat(attachment.getExpiresAt()).isEqualTo(savedUpload.getExpiresAt()));
    }

    /**
     * Expired upload sessions are rejected using absolute instant comparison before part signing.
     */
    @Test
    void requestMultipartPartUrls_rejectsExpiredUploadSession() {
        MediaUpload upload = buildUpload(MessageType.IMAGE, ChatScope.PUBLIC, null);
        upload.setExpiresAt(Instant.now().minusSeconds(1));

        when(mediaUploadRepository.findByUploadSessionIdAndUploadId(UPLOAD_SESSION_ID, ATTACHMENT_ID))
                .thenReturn(java.util.Optional.of(upload));

        assertThatThrownBy(() -> mediaUploadSessionService.requestMultipartPartUrls(
                        user,
                        UPLOAD_SESSION_ID,
                        ATTACHMENT_ID,
                        new RequestMultipartPartUrlsRequest(List.of(1))))
                .isInstanceOf(com.hello.chatapp.exception.BadRequestException.class)
                .hasMessage("Upload session has expired");
    }

    /**
     * First {@code /parts} call wins CAS: creates provider upload, claims id, skips abort, returns part URLs.
     */
    @Test
    void requestMultipartPartUrls_initializesProviderMultipartUploadId() {
        MediaUpload upload = buildUpload(MessageType.VIDEO, ChatScope.PUBLIC, null);
        upload.setRequestedSizeBytes(20L * 1024 * 1024);

        when(mediaUploadRepository.findByUploadSessionIdAndUploadId(UPLOAD_SESSION_ID, ATTACHMENT_ID))
                .thenReturn(java.util.Optional.of(upload));
        when(mediaStorageProperties.getMultipartThresholdBytes()).thenReturn(10L * 1024 * 1024);
        when(objectStorageProviderRegistry.getProvider(ObjectStorageProviderType.MINIO))
                .thenReturn(objectStorageProvider);
        when(objectStorageProvider.createMultipartUpload(upload.getObjectKey()))
                .thenReturn("provider-upload-id");
        when(mediaUploadRepository.claimMultipartUploadId(
                        upload.getId(), "provider-upload-id", UploadSessionStatus.UPLOAD_INITIATED))
                .thenReturn(1);
        when(mediaUploadRepository.save(upload)).thenReturn(upload);
        when(objectStorageProvider.buildMultipartUploadPartUrl(upload.getObjectKey(), "provider-upload-id", 1))
                .thenReturn("part-1-url");
        when(objectStorageProvider.buildMultipartUploadPartUrl(upload.getObjectKey(), "provider-upload-id", 2))
                .thenReturn("part-2-url");

        RequestMultipartPartUrlsResponse response = mediaUploadSessionService.requestMultipartPartUrls(
                user,
                UPLOAD_SESSION_ID,
                ATTACHMENT_ID,
                new RequestMultipartPartUrlsRequest(List.of(1, 2)));

        assertThat(response.getMultipartUploadId()).isEqualTo("provider-upload-id");
        assertThat(response.getParts()).extracting("partNumber").containsExactly(1, 2);
        assertThat(upload.getMultipartUploadId()).isEqualTo("provider-upload-id");
        assertThat(upload.getStatus()).isEqualTo(UploadSessionStatus.UPLOAD_IN_PROGRESS);
        verify(objectStorageProvider).createMultipartUpload(upload.getObjectKey());
        verify(mediaUploadRepository).claimMultipartUploadId(
                upload.getId(), "provider-upload-id", UploadSessionStatus.UPLOAD_INITIATED);
        verify(objectStorageProvider, never()).abortMultipartUpload(anyString(), anyString());
        verify(mediaUploadRepository).save(upload);
    }

    /**
     * Later {@code /parts} batches reuse an existing multipart id and must not create or claim again.
     */
    @Test
    void requestMultipartPartUrls_whenMultipartAlreadyInitialized_skipsCreateAndClaim() {
        MediaUpload upload = buildUpload(MessageType.VIDEO, ChatScope.PUBLIC, null);
        upload.setRequestedSizeBytes(20L * 1024 * 1024);
        upload.setMultipartUploadId("existing-upload-id");
        upload.setStatus(UploadSessionStatus.UPLOAD_IN_PROGRESS);

        when(mediaUploadRepository.findByUploadSessionIdAndUploadId(UPLOAD_SESSION_ID, ATTACHMENT_ID))
                .thenReturn(java.util.Optional.of(upload));
        when(mediaStorageProperties.getMultipartThresholdBytes()).thenReturn(10L * 1024 * 1024);
        when(objectStorageProviderRegistry.getProvider(ObjectStorageProviderType.MINIO))
                .thenReturn(objectStorageProvider);
        when(mediaUploadRepository.save(upload)).thenReturn(upload);
        when(objectStorageProvider.buildMultipartUploadPartUrl(upload.getObjectKey(), "existing-upload-id", 5))
                .thenReturn("part-5-url");

        RequestMultipartPartUrlsResponse response = mediaUploadSessionService.requestMultipartPartUrls(
                user,
                UPLOAD_SESSION_ID,
                ATTACHMENT_ID,
                new RequestMultipartPartUrlsRequest(List.of(5)));

        assertThat(response.getMultipartUploadId()).isEqualTo("existing-upload-id");
        assertThat(response.getParts()).extracting("partNumber").containsExactly(5);
        verify(objectStorageProvider, never()).createMultipartUpload(anyString());
        verify(mediaUploadRepository, never()).claimMultipartUploadId(anyLong(), anyString(), any(UploadSessionStatus.class));
        verify(objectStorageProvider, never()).abortMultipartUpload(anyString(), anyString());
    }

    /**
     * Lost CAS aborts the orphaned provider upload and signs parts with the winner's id.
     */
    @Test
    void requestMultipartPartUrls_whenCasLoses_abortsCandidateAndUsesWinningId() {
        MediaUpload upload = buildUpload(MessageType.VIDEO, ChatScope.PUBLIC, null);
        upload.setRequestedSizeBytes(20L * 1024 * 1024);

        MediaUpload reloaded = buildUpload(MessageType.VIDEO, ChatScope.PUBLIC, null);
        reloaded.setRequestedSizeBytes(20L * 1024 * 1024);
        reloaded.setMultipartUploadId("winning-upload-id");
        reloaded.setStatus(UploadSessionStatus.UPLOAD_IN_PROGRESS);

        when(mediaUploadRepository.findByUploadSessionIdAndUploadId(UPLOAD_SESSION_ID, ATTACHMENT_ID))
                .thenReturn(java.util.Optional.of(upload));
        when(mediaStorageProperties.getMultipartThresholdBytes()).thenReturn(10L * 1024 * 1024);
        when(objectStorageProviderRegistry.getProvider(ObjectStorageProviderType.MINIO))
                .thenReturn(objectStorageProvider);
        when(objectStorageProvider.createMultipartUpload(upload.getObjectKey()))
                .thenReturn("losing-upload-id");
        when(mediaUploadRepository.claimMultipartUploadId(
                        upload.getId(), "losing-upload-id", UploadSessionStatus.UPLOAD_INITIATED))
                .thenReturn(0);
        when(mediaUploadRepository.findById(upload.getId())).thenReturn(java.util.Optional.of(reloaded));
        when(mediaUploadRepository.save(upload)).thenReturn(upload);
        when(objectStorageProvider.buildMultipartUploadPartUrl(upload.getObjectKey(), "winning-upload-id", 1))
                .thenReturn("part-1-url");

        RequestMultipartPartUrlsResponse response = mediaUploadSessionService.requestMultipartPartUrls(
                user,
                UPLOAD_SESSION_ID,
                ATTACHMENT_ID,
                new RequestMultipartPartUrlsRequest(List.of(1)));

        assertThat(response.getMultipartUploadId()).isEqualTo("winning-upload-id");
        assertThat(upload.getMultipartUploadId()).isEqualTo("winning-upload-id");
        assertThat(response.getParts()).singleElement().extracting("presignedUrl").isEqualTo("part-1-url");
        verify(objectStorageProvider).abortMultipartUpload(upload.getObjectKey(), "losing-upload-id");
        verify(objectStorageProvider, never()).buildMultipartUploadPartUrl(
                eq(upload.getObjectKey()), eq("losing-upload-id"), anyInt());
        verify(mediaUploadRepository).save(upload);
    }

    /**
     * Lost CAS with a missing winner id is an invariant failure after abort.
     */
    @Test
    void requestMultipartPartUrls_whenCasLosesAndWinningIdMissing_failsFast() {
        MediaUpload upload = buildUpload(MessageType.VIDEO, ChatScope.PUBLIC, null);
        upload.setRequestedSizeBytes(20L * 1024 * 1024);

        MediaUpload reloaded = buildUpload(MessageType.VIDEO, ChatScope.PUBLIC, null);
        reloaded.setRequestedSizeBytes(20L * 1024 * 1024);
        reloaded.setMultipartUploadId(null);

        when(mediaUploadRepository.findByUploadSessionIdAndUploadId(UPLOAD_SESSION_ID, ATTACHMENT_ID))
                .thenReturn(java.util.Optional.of(upload));
        when(mediaStorageProperties.getMultipartThresholdBytes()).thenReturn(10L * 1024 * 1024);
        when(objectStorageProviderRegistry.getProvider(ObjectStorageProviderType.MINIO))
                .thenReturn(objectStorageProvider);
        when(objectStorageProvider.createMultipartUpload(upload.getObjectKey()))
                .thenReturn("losing-upload-id");
        when(mediaUploadRepository.claimMultipartUploadId(
                        upload.getId(), "losing-upload-id", UploadSessionStatus.UPLOAD_INITIATED))
                .thenReturn(0);
        when(mediaUploadRepository.findById(upload.getId())).thenReturn(java.util.Optional.of(reloaded));

        assertThatThrownBy(() -> mediaUploadSessionService.requestMultipartPartUrls(
                        user,
                        UPLOAD_SESSION_ID,
                        ATTACHMENT_ID,
                        new RequestMultipartPartUrlsRequest(List.of(1))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Multipart upload id missing after lost CAS");

        verify(objectStorageProvider).abortMultipartUpload(upload.getObjectKey(), "losing-upload-id");
        verify(mediaUploadRepository, never()).save(any());
    }

    @Test
    void completeUploadSession_multipartAttachment_completesProviderUploadBeforePersistingMessage() {
        MediaUpload upload = buildUpload(MessageType.VIDEO, ChatScope.PUBLIC, null);
        upload.setRequestedSizeBytes(20L * 1024 * 1024);
        upload.setMultipartUploadId("provider-upload-id");
        Message savedMessage = buildMessage(MessageType.VIDEO, null);
        MessageResponse response = MessageResponse.builder().id(MESSAGE_ID).build();

        when(mediaUploadRepository.findByUploadSessionIdForUpdate(UPLOAD_SESSION_ID))
                .thenReturn(List.of(upload));
        when(mediaStorageProperties.getMultipartThresholdBytes()).thenReturn(10L * 1024 * 1024);
        when(objectStorageProviderRegistry.getProvider(ObjectStorageProviderType.MINIO))
                .thenReturn(objectStorageProvider);
        when(objectStorageProvider.getObjectSize(upload.getObjectKey()))
                .thenReturn(OptionalLong.of(20L * 1024 * 1024));
        stubCleanScan(upload);
        when(messageService.savePublicMediaMessage(eq(user), eq(MessageType.VIDEO), anyList()))
                .thenReturn(savedMessage);
        when(messageResponseMapper.toResponse(savedMessage)).thenReturn(response);

        mediaUploadSessionService.completeUploadSession(
                user,
                UPLOAD_SESSION_ID,
                new CompleteMediaMessageRequest(List.of(new CompleteMediaAttachmentRequest(
                        ATTACHMENT_ID,
                        null,
                        List.of(
                                new CompletedMultipartPartRequest(2, "\"etag-2\""),
                                new CompletedMultipartPartRequest(1, "\"etag-1\""))))));

        verify(objectStorageProvider).completeMultipartUpload(eq(upload.getObjectKey()), eq("provider-upload-id"), anyList());
        verify(objectStorageProvider).getObjectSize(upload.getObjectKey());
        verify(messageService).savePublicMediaMessage(eq(user), eq(MessageType.VIDEO), anyList());
        assertThat(upload.getStatus()).isEqualTo(UploadSessionStatus.UPLOAD_SESSION_COMPLETED);
    }

    /**
     * MED-015 precondition (record 50): completing a photo upload stores the new message's id on
     * the session, so a later repeat can find it.
     */
    @Test
    void msg015_firstCompletion_storesMessageIdOnUploads() {
        stubSuccessfulCompletion(MessageType.IMAGE);
        MediaUpload upload = mediaUploadRepository.findByUploadSessionIdForUpdate(UPLOAD_SESSION_ID).getFirst();

        // Precondition: a photo upload was completed.
        mediaUploadSessionService.completeUploadSession(user, UPLOAD_SESSION_ID, completionRequest(ATTACHMENT_ID));

        // Expected: the session is completed and points at the message.
        assertThat(upload.getStatus()).isEqualTo(UploadSessionStatus.UPLOAD_SESSION_COMPLETED);
        assertThat(upload.getMessageId()).isEqualTo(MESSAGE_ID);
    }

    /**
     * MED-015 step 1 (record 50): completing the session again returns the same message and
     * saves, publishes and enqueues nothing.
     */
    @Test
    void msg015_completeAgain_returnsSameMessageWithoutCreatingAnother() {
        // Precondition: a photo upload was completed.
        MediaUpload upload = buildCompletedUpload();
        Message existingMessage = buildMessage(MessageType.IMAGE, null);
        MessageResponse existingResponse = MessageResponse.builder().id(MESSAGE_ID).build();
        when(mediaUploadRepository.findByUploadSessionIdForUpdate(UPLOAD_SESSION_ID)).thenReturn(List.of(upload));
        when(messageRepository.findWithMediaById(MESSAGE_ID)).thenReturn(Optional.of(existingMessage));
        when(messageResponseMapper.toResponse(existingMessage)).thenReturn(existingResponse);

        // Step 1. Complete it again, as after a lost response.
        MessageResponse response = mediaUploadSessionService.completeUploadSession(
                user, UPLOAD_SESSION_ID, completionRequest(ATTACHMENT_ID));

        // Expected: there is still one message.
        assertThat(response).isSameAs(existingResponse);
        verify(messageService, never()).savePublicMediaMessage(any(), any(), anyList());
        verify(objectStorageProviderRegistry, never()).getProvider(any());
        assertThat(TransactionSynchronizationManager.getSynchronizations()).isEmpty();
    }

    /**
     * MED-015 step 1 after the session expired (record 50): a late repeat still gets the message,
     * because the completed check comes before the expiry check.
     */
    @Test
    void msg015_completeAgainAfterExpiry_returnsSameMessage() {
        // Precondition: a photo upload was completed, and its session has expired since.
        MediaUpload upload = buildCompletedUpload();
        upload.setExpiresAt(Instant.now().minusSeconds(60));
        Message existingMessage = buildMessage(MessageType.IMAGE, null);
        MessageResponse existingResponse = MessageResponse.builder().id(MESSAGE_ID).build();
        when(mediaUploadRepository.findByUploadSessionIdForUpdate(UPLOAD_SESSION_ID)).thenReturn(List.of(upload));
        when(messageRepository.findWithMediaById(MESSAGE_ID)).thenReturn(Optional.of(existingMessage));
        when(messageResponseMapper.toResponse(existingMessage)).thenReturn(existingResponse);

        // Step 1. Complete it again, as after a lost response.
        MessageResponse response = mediaUploadSessionService.completeUploadSession(
                user, UPLOAD_SESSION_ID, completionRequest(ATTACHMENT_ID));

        // Expected: there is still one message.
        assertThat(response).isSameAs(existingResponse);
        verify(messageService, never()).savePublicMediaMessage(any(), any(), anyList());
    }

    /**
     * Not a matrix row (record 50, PR review): repeating a completed group upload needs the same
     * READ_MESSAGES as group history, so a former member gets no fresh media URLs.
     */
    @Test
    void completeUploadSession_completedGroupUploadAfterLeaving_isRefused() {
        Group group = new Group();
        group.setId(100L);
        MediaUpload upload = buildCompletedUpload();
        upload.setChatScope(ChatScope.GROUP);
        upload.setGroup(group);
        when(mediaUploadRepository.findByUploadSessionIdForUpdate(UPLOAD_SESSION_ID)).thenReturn(List.of(upload));
        when(groupAuthorizationService.requirePermission(user, 100L, GroupPermission.READ_MESSAGES))
                .thenThrow(new ForbiddenException("You are not a member of this group"));

        assertThatThrownBy(() -> mediaUploadSessionService.completeUploadSession(
                        user, UPLOAD_SESSION_ID, completionRequest(ATTACHMENT_ID)))
                .isInstanceOf(ForbiddenException.class);

        verify(messageRepository, never()).findWithMediaById(anyLong());
    }

    /**
     * Not a matrix row (record 50, PR review): a current member repeating a completed group upload
     * still gets the same message.
     */
    @Test
    void completeUploadSession_completedGroupUploadByMember_returnsSameMessage() {
        Group group = new Group();
        group.setId(100L);
        MediaUpload upload = buildCompletedUpload();
        upload.setChatScope(ChatScope.GROUP);
        upload.setGroup(group);
        Message existingMessage = buildMessage(MessageType.IMAGE, group);
        MessageResponse existingResponse = MessageResponse.builder().id(MESSAGE_ID).build();
        when(mediaUploadRepository.findByUploadSessionIdForUpdate(UPLOAD_SESSION_ID)).thenReturn(List.of(upload));
        when(groupAuthorizationService.requirePermission(user, 100L, GroupPermission.READ_MESSAGES))
                .thenReturn(group);
        when(messageRepository.findWithMediaById(MESSAGE_ID)).thenReturn(Optional.of(existingMessage));
        when(messageResponseMapper.toResponse(existingMessage)).thenReturn(existingResponse);

        MessageResponse response = mediaUploadSessionService.completeUploadSession(
                user, UPLOAD_SESSION_ID, completionRequest(ATTACHMENT_ID));

        assertThat(response).isSameAs(existingResponse);
        verify(messageService, never()).saveGroupMediaMessage(any(), any(), any(), anyList());
    }

    /**
     * Not a matrix row (record 50, decided): a session completed before V19 has no message id, so
     * a repeat is refused instead of creating a second message.
     */
    @Test
    void completeUploadSession_completedWithoutMessageId_isRefused() {
        MediaUpload upload = buildCompletedUpload();
        upload.setMessageId(null);
        when(mediaUploadRepository.findByUploadSessionIdForUpdate(UPLOAD_SESSION_ID)).thenReturn(List.of(upload));

        assertThatThrownBy(() -> mediaUploadSessionService.completeUploadSession(
                        user, UPLOAD_SESSION_ID, completionRequest(ATTACHMENT_ID)))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("already completed");

        verify(messageService, never()).savePublicMediaMessage(any(), any(), anyList());
    }

    /**
     * MED-056 step 1: a file larger or smaller than declared is refused and removed.
     */
    @ParameterizedTest
    @ValueSource(longs = {1023L, 1025L, 500L * 1024 * 1024})
    void med056_singlePartWithAnotherSize_isRefusedAndDeleted(long storedSize) {
        // Precondition: user A declared a 1024-byte photo and uploaded a file of another size.
        MediaUpload upload = buildUpload(MessageType.IMAGE, ChatScope.PUBLIC, null);

        // Step 1. Complete the upload. Expected: refused, removed, no scan and no message.
        assertRefusedAndDeleted(upload, storedSize, completionRequest(ATTACHMENT_ID));
    }

    /**
     * MED-056 step 2: the same holds for an upload in parts, whose size is known only once it is assembled.
     */
    @Test
    void med056_multipartWithAnotherSize_isRefusedAndDeleted() {
        // Precondition: user A declared a 20 MB video and uploaded parts of 500 MB in total.
        MediaUpload upload = buildUpload(MessageType.VIDEO, ChatScope.PUBLIC, null);
        upload.setRequestedSizeBytes(20L * 1024 * 1024);
        upload.setMultipartUploadId("provider-upload-id");

        // Step 2. Complete the upload. Expected: refused, removed, no scan and no message.
        assertRefusedAndDeleted(upload, 500L * 1024 * 1024, new CompleteMediaMessageRequest(List.of(
                new CompleteMediaAttachmentRequest(
                        ATTACHMENT_ID, null, List.of(new CompletedMultipartPartRequest(1, "\"etag-1\""))))));
    }

    /**
     * Not a matrix row: when the storage cannot delete the object, the client still gets the 400.
     */
    @Test
    void completeUploadSession_rejectedObjectCannotBeDeleted_isStillRefused() {
        doThrow(new IllegalStateException("storage down")).when(objectStorageProvider).deleteObject(anyString());

        assertRefusedAndDeleted(
                buildUpload(MessageType.IMAGE, ChatScope.PUBLIC, null), 1025L, completionRequest(ATTACHMENT_ID));
    }

    /**
     * Completes the upload while storage reports the given size, and checks that it is refused and cleaned up.
     */
    private void assertRefusedAndDeleted(MediaUpload upload, long storedSize, CompleteMediaMessageRequest request) {
        when(mediaUploadRepository.findByUploadSessionIdForUpdate(UPLOAD_SESSION_ID)).thenReturn(List.of(upload));
        when(mediaStorageProperties.getMultipartThresholdBytes()).thenReturn(10L * 1024 * 1024);
        when(objectStorageProviderRegistry.getProvider(ObjectStorageProviderType.MINIO))
                .thenReturn(objectStorageProvider);
        when(objectStorageProvider.getObjectSize(upload.getObjectKey())).thenReturn(OptionalLong.of(storedSize));

        assertThatThrownBy(() -> mediaUploadSessionService.completeUploadSession(user, UPLOAD_SESSION_ID, request))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("does not match the declared size");

        verify(objectStorageProvider).deleteObject(upload.getObjectKey());
        verify(malwareScanService, never()).scan(any());
        verify(messageService, never()).savePublicMediaMessage(any(), any(), anyList());
    }

    /**
     * Captures the media rows passed to the public media-message save.
     *
     * @return saved media rows
     */
    @SuppressWarnings("unchecked")
    private List<MessageMedia> savedPublicMedia() {
        ArgumentCaptor<List<MessageMedia>> captor = ArgumentCaptor.forClass(List.class);
        verify(messageService).savePublicMediaMessage(eq(user), eq(MessageType.IMAGE), captor.capture());
        return captor.getValue();
    }

    /**
     * Lets the scan pass and stores its verdict on the upload, as the update query does.
     */
    private void stubCleanScan(MediaUpload upload) {
        when(malwareScanService.scan(upload)).thenReturn(new MalwareScanResult(MediaScanStatus.SCAN_PASSED, null));
        when(mediaUploadRepository.recordScanResult(eq(upload.getId()), eq(MediaScanStatus.SCAN_PASSED), any(), any()))
                .thenAnswer(invocation -> {
                    upload.setScanStatus(MediaScanStatus.SCAN_PASSED);
                    return 1;
                });
    }

    private MessageResponse stubSuccessfulCompletion(MessageType messageType) {
        MediaUpload upload = buildUpload(messageType, ChatScope.PUBLIC, null);
        Message savedMessage = buildMessage(messageType, null);
        MessageResponse response = MessageResponse.builder().id(MESSAGE_ID).build();

        when(mediaUploadRepository.findByUploadSessionIdForUpdate(UPLOAD_SESSION_ID))
                .thenReturn(List.of(upload));
        when(mediaStorageProperties.getMultipartThresholdBytes()).thenReturn(10L * 1024 * 1024);
        when(objectStorageProviderRegistry.getProvider(ObjectStorageProviderType.MINIO))
                .thenReturn(objectStorageProvider);
        when(objectStorageProvider.getObjectSize(anyString())).thenReturn(OptionalLong.of(1024L));
        stubCleanScan(upload);
        when(messageService.savePublicMediaMessage(eq(user), eq(messageType), anyList()))
                .thenReturn(savedMessage);
        when(messageResponseMapper.toResponse(savedMessage)).thenReturn(response);
        return response;
    }

    private MessageResponse stubSuccessfulGroupCompletion(MessageType messageType, Group group) {
        MediaUpload upload = buildUpload(messageType, ChatScope.GROUP, group);
        Message savedMessage = buildMessage(messageType, group);
        MessageResponse response = MessageResponse.builder().id(MESSAGE_ID).build();

        when(mediaUploadRepository.findByUploadSessionIdForUpdate(UPLOAD_SESSION_ID))
                .thenReturn(List.of(upload));
        when(mediaStorageProperties.getMultipartThresholdBytes()).thenReturn(10L * 1024 * 1024);
        when(objectStorageProviderRegistry.getProvider(ObjectStorageProviderType.MINIO))
                .thenReturn(objectStorageProvider);
        when(objectStorageProvider.getObjectSize(anyString())).thenReturn(OptionalLong.of(1024L));
        stubCleanScan(upload);
        when(groupAuthorizationService.requireActivePermission(user, group.getId(), GroupPermission.SEND_MESSAGES))
                .thenReturn(group);
        when(messageService.saveGroupMediaMessage(eq(group), eq(user), eq(messageType), anyList()))
                .thenReturn(savedMessage);
        when(messageResponseMapper.toResponse(savedMessage)).thenReturn(response);
        return response;
    }

    private MediaUpload buildUpload(MessageType messageType, ChatScope chatScope, Group group) {
        MediaUpload upload = new MediaUpload();
        upload.setId(1L);
        upload.setUploadId(ATTACHMENT_ID);
        upload.setUser(user);
        upload.setChatScope(chatScope);
        upload.setGroup(group);
        upload.setUploadSessionId(UPLOAD_SESSION_ID);
        upload.setRequestedMessageType(messageType);
        upload.setRequestedFilename("photo.jpg");
        upload.setRequestedSizeBytes(1024L);
        upload.setRequestedMimeType("image/jpeg");
        upload.setStorageProvider(ObjectStorageProviderType.MINIO);
        upload.setBucket("media-bucket");
        upload.setObjectKey("media/7/image/object.jpg");
        upload.setStatus(UploadSessionStatus.UPLOAD_INITIATED);
        upload.setExpiresAt(Instant.now().plusSeconds(3600));
        return upload;
    }

    /**
     * Builds a public photo upload that a previous call already completed as {@link #MESSAGE_ID}.
     */
    private MediaUpload buildCompletedUpload() {
        MediaUpload upload = buildUpload(MessageType.IMAGE, ChatScope.PUBLIC, null);
        upload.setStatus(UploadSessionStatus.UPLOAD_SESSION_COMPLETED);
        upload.setMessageId(MESSAGE_ID);
        return upload;
    }

    private Message buildMessage(MessageType messageType, Group group) {
        Message message = new Message();
        message.setId(MESSAGE_ID);
        message.setUser(user);
        message.setGroup(group);
        message.setMessageType(messageType);
        message.setTimestamp(Instant.now());
        return message;
    }

    private CompleteMediaMessageRequest completionRequest(String attachmentId) {
        return new CompleteMediaMessageRequest(List.of(
                new CompleteMediaAttachmentRequest(attachmentId, "\"etag-1\"", null)));
    }

    private void triggerAfterCommit() {
        for (TransactionSynchronization synchronization : TransactionSynchronizationManager.getSynchronizations()) {
            synchronization.afterCommit();
        }
    }

    private void triggerAfterCompletion(int status) {
        for (TransactionSynchronization synchronization : TransactionSynchronizationManager.getSynchronizations()) {
            synchronization.afterCompletion(status);
        }
    }
}
