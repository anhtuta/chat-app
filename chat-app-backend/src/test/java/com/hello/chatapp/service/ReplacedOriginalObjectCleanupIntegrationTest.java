package com.hello.chatapp.service;

import com.hello.chatapp.config.MediaProcessingIntegrationProperties;
import com.hello.chatapp.entity.Message;
import com.hello.chatapp.entity.MessageMedia;
import com.hello.chatapp.constant.MessageType;
import com.hello.chatapp.entity.User;
import com.hello.chatapp.repository.MessageMediaRepository;
import com.hello.chatapp.repository.MessageRepository;
import com.hello.chatapp.repository.UserRepository;
import com.hello.chatapp.storage.ObjectStorageProvider;
import com.hello.chatapp.storage.ObjectStorageProviderRegistry;
import com.hello.chatapp.storage.ObjectStorageProviderType;
import com.hello.chatapp.support.IsolatedH2DataSourceSupport;
import com.hello.chatapp.util.AfterCommit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * Covers replaced-original cleanup against a real repository and real transaction boundaries.
 */
@DataJpaTest
@DirtiesContext
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class ReplacedOriginalObjectCleanupIntegrationTest {

    private static final String ORIGINAL_KEY = "media/1/video/input.mov";

    /**
     * Gives this test class its own in-memory database.
     */
    @DynamicPropertySource
    static void registerIsolatedDataSource(DynamicPropertyRegistry registry) {
        IsolatedH2DataSourceSupport.register(registry, ReplacedOriginalObjectCleanupIntegrationTest.class);
    }

    @Autowired
    private MessageMediaRepository messageMediaRepository;

    @Autowired
    private MessageRepository messageRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    /**
     * The callback path deletes after commit, so clearing the pending key needs its own transaction.
     */
    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void deleteOriginal_afterCommit_clearsPendingKey() {
        Long mediaId = saveMediaWithPendingCleanup();
        ReplacedOriginalObjectCleanupService cleanupService = new ReplacedOriginalObjectCleanupService(
                messageMediaRepository,
                mock(ObjectStorageProviderRegistry.class),
                new MediaProcessingIntegrationProperties());
        ObjectStorageProvider provider = mock(ObjectStorageProvider.class);

        new TransactionTemplate(transactionManager).executeWithoutResult(status ->
                AfterCommit.run(() -> cleanupService.deleteOriginal(mediaId, provider, ORIGINAL_KEY)));

        assertThat(messageMediaRepository.findById(mediaId).orElseThrow().getReplacedOriginalObjectKey())
                .isNull();
    }

    /**
     * Persists one video attachment whose original still awaits deletion.
     */
    private Long saveMediaWithPendingCleanup() {
        Message message = new Message();
        message.setUser(userRepository.saveAndFlush(new User("uploader", "secret", "Uploader")));
        message.setMessageType(MessageType.VIDEO);
        message = messageRepository.saveAndFlush(message);

        MessageMedia media = new MessageMedia();
        media.setMessage(message);
        media.setStorageProvider(ObjectStorageProviderType.S3);
        media.setBucket("chat-media");
        media.setObjectKey("media/1/video/input.transcoded.mp4");
        media.setOriginalFilename("input.mov");
        media.setDeclaredMimeType("video/quicktime");
        media.setSizeBytes(1L);
        media.setReplacedOriginalObjectKey(ORIGINAL_KEY);
        return messageMediaRepository.saveAndFlush(media).getId();
    }
}
