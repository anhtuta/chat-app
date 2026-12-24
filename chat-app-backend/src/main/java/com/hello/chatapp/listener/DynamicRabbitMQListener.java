package com.hello.chatapp.listener;

import com.hello.chatapp.config.CustomRabbitMQBrokerHandler;
import com.hello.chatapp.service.GroupSubscriptionRevocationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageListener;
import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Dynamic message listener that consumes from the per-instance inbound queue.
 * 
 * This class is responsible for:
 * - Creating and managing RabbitMQ listeners (SimpleMessageListenerContainer objects)
 * - Processing messages (checking instance ID, deserializing, forwarding)
 */
@Component
public class DynamicRabbitMQListener {

    private static final Logger logger = LoggerFactory.getLogger(DynamicRabbitMQListener.class);

    private final ConnectionFactory connectionFactory;
    private final MessageConverter messageConverter;

    private SimpMessagingTemplate messagingTemplate;

    private GroupSubscriptionRevocationService groupSubscriptionRevocationService;

    @Value("${spring.application.instance-id:${random.uuid}}")
    private String instanceId;

    // Track active listeners: queueName -> MessageListenerContainer (concurrent start/stop safe)
    private final ConcurrentHashMap<String, SimpleMessageListenerContainer> activeListeners = new ConcurrentHashMap<>();

    public DynamicRabbitMQListener(ConnectionFactory connectionFactory, MessageConverter messageConverter) {
        this.connectionFactory = connectionFactory;
        this.messageConverter = messageConverter;
    }

    @Autowired
    @Lazy
    public void setMessagingTemplate(SimpMessagingTemplate messagingTemplate) {
        this.messagingTemplate = messagingTemplate;
    }

    /**
     * Lazy because the revocation service depends on the broker handler, which depends on this listener.
     */
    @Autowired
    @Lazy
    public void setGroupSubscriptionRevocationService(GroupSubscriptionRevocationService service) {
        this.groupSubscriptionRevocationService = service;
    }

    /**
     * Starts listening to a queue.
     * Called once when the instance queue is created.
     */
    public void startListening(String queueName) {
        startListening(queueName, null);
    }

    /**
     * Compatibility overload for older call sites. The destination is carried per message
     * in a header, not fixed per queue.
     */
    public void startListening(String queueName, String ignoredDestination) {
        // Atomic contains-and-add: only one thread creates/starts a container per queueName.
        // ConcurrentHashMap.computeIfAbsent runs the mapping function at most once per key.
        boolean[] created = { false };
        activeListeners.computeIfAbsent(queueName, name -> {
            created[0] = true;
            logger.debug("Starting listener for queue: {}, instanceId: {}", name, instanceId);

            SimpleMessageListenerContainer container = new SimpleMessageListenerContainer();
            container.setConnectionFactory(Objects.requireNonNull(connectionFactory));
            container.setQueueNames(name);
            container.setMessageListener(new MessageListener() {
                @Override
                public void onMessage(Message message) {
                    try {
                        // Check if message came from this instance (skip to avoid duplicate)
                        String sourceInstanceId = (String) message.getMessageProperties().getHeaders().get("source-instance-id");
                        if (instanceId.equals(sourceInstanceId)) {
                            logger.debug("Skipping message from same instance: queue={}, instanceId={}", name, instanceId);
                            return;
                        }

                        if (CustomRabbitMQBrokerHandler.getGroupAccessRevocationsExchange()
                                .equals(message.getMessageProperties().getReceivedExchange())) {
                            revokeLocally(message);
                            return;
                        }

                        // Deserialize payload using the configured MessageConverter
                        Object payload = messageConverter.fromMessage(message);
                        String destination = (String) message.getMessageProperties().getHeaders()
                                .get(CustomRabbitMQBrokerHandler.getDestinationHeader());
                        if (destination == null) {
                            logger.warn("Skipping RabbitMQ message without STOMP destination header: queue={}", name);
                            return;
                        }

                        logger.info("Received message from queue: {}, destination: {}, instanceId: {}",
                                name, destination, instanceId);

                        // Forward to local subscribers
                        forwardToLocalSubscribers(destination, payload);
                    } catch (Exception e) {
                        logger.error("Error processing message from queue: {}", name, e);
                    }
                }
            });

            container.start();
            logger.info("Started listener for queue: {}", name);
            return container;
        });

        if (!created[0]) {
            logger.debug("Listener already exists for queue: {}", queueName);
        }
    }

    /**
     * Stops listening to a queue.
     * Called when a subscription is removed.
     */
    public void stopListening(String queueName) {
        // Atomic remove so a concurrent startListening cannot observe a half-removed entry.
        SimpleMessageListenerContainer container = activeListeners.remove(queueName);
        if (container != null) {
            logger.debug("Stopping listener for queue: {}, instanceId: {}", queueName, instanceId);
            // Stop the consumer before deleting the queue, otherwise the container may throw errors
            // trying to consume from a non-existent queue
            container.stop();
            logger.info("Stopped listener for queue: {}", queueName);
        }
    }

    /**
     * Ends, on this instance, the subscriptions named by a revocation from another instance.
     */
    private void revokeLocally(Message message) {
        Map<String, Object> headers = message.getMessageProperties().getHeaders();
        Object groupId = headers.get(CustomRabbitMQBrokerHandler.REVOKED_GROUP_ID_HEADER);
        Object username = headers.get(CustomRabbitMQBrokerHandler.REVOKED_USERNAME_HEADER);
        if (!(groupId instanceof Number number) || !(username instanceof String name)) {
            logger.warn("Skipping group access revocation without group or user: headers={}", headers);
            return;
        }
        groupSubscriptionRevocationService.revokeLocal(number.longValue(), name);
    }

    /**
     * Forwards message to local WebSocket subscribers.
     * Without this, messages from other instances would be received from RabbitMQ
     * but never delivered to local WebSocket clients.
     * Note: SimpMessagingTemplate.convertAndSend() is safe to call even when there are no subscribers.
     * It will simply publish to the destination, and if no one is subscribed, nothing happens.
     */
    private void forwardToLocalSubscribers(String destination, Object payload) {
        if (messagingTemplate != null) {
            logger.debug("Forwarding to local subscribers: destination={}, instanceId={}", destination, instanceId);
            messagingTemplate.convertAndSend(Objects.requireNonNull(destination), Objects.requireNonNull(payload));
        } else {
            logger.warn("SimpMessagingTemplate is not set, cannot forward message to local subscribers");
        }
    }
}

