package com.hello.chatapp.config;

import com.hello.chatapp.config.CustomRabbitMQBrokerHandler.LocalSubscription;
import com.hello.chatapp.service.GroupUpdatesSubscriptionRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for the local subscription tracking of {@link CustomRabbitMQBrokerHandler}.
 */
@ExtendWith(MockitoExtension.class)
class CustomRabbitMQBrokerHandlerTest {

    private static final int ROUNDS = 5_000;

    @Mock
    private RabbitTemplate rabbitTemplate;

    @Mock
    private AmqpAdmin amqpAdmin;

    @Mock
    private GroupUpdatesSubscriptionRegistry groupUpdatesSubscriptionRegistry;

    private CustomRabbitMQBrokerHandler handler;

    @BeforeEach
    void setUp() {
        handler = new CustomRabbitMQBrokerHandler(rabbitTemplate, amqpAdmin, null, groupUpdatesSubscriptionRegistry);
        ReflectionTestUtils.setField(handler, "instanceQueueName", "chat.instance.test");
    }

    /**
     * An UNSUBSCRIBE that empties a session's subscriptions while another SUBSCRIBE of the session runs does not
     * drop the new subscription, so a later revocation still finds it. Repeated, as the race needs a close
     * interleaving.
     */
    @Test
    void unsubscribeOfLastSubscription_keepsConcurrentSubscribeOfSameSession() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < ROUNDS; round++) {
                String sessionId = "session-" + round;
                handler.handleSubscribe(sessionId, "sub-a", "/topic/group.1", "bob");
                CyclicBarrier start = new CyclicBarrier(2);

                Future<?> unsubscribe = executor.submit(() -> {
                    start.await();
                    handler.handleUnsubscribe(sessionId, "sub-a");
                    return null;
                });
                Future<?> subscribe = executor.submit(() -> {
                    start.await();
                    handler.handleSubscribe(sessionId, "sub-b", "/topic/group.2", "bob");
                    return null;
                });
                unsubscribe.get();
                subscribe.get();

                assertThat(handler.findUserSubscriptions("bob", "/topic/group.2"))
                        .as("round %d", round)
                        .contains(new LocalSubscription(sessionId, "sub-b"));
                handler.handleDisconnect(sessionId);
            }
        } finally {
            executor.shutdownNow();
        }
    }
}
