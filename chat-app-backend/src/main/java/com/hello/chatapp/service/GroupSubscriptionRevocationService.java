package com.hello.chatapp.service;

import com.hello.chatapp.config.CustomRabbitMQBrokerHandler;
import com.hello.chatapp.config.CustomRabbitMQBrokerHandler.LocalSubscription;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.broker.SimpleBrokerMessageHandler;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;

/**
 * Ends a user's subscriptions to {@code /topic/group.{groupId}} on the server once they lose access to the group,
 * so a client that does not unsubscribe stops receiving its messages. Called after a kick, ban or leave commits.
 * <p>
 * A revocation covers every session of the user on this instance and is sent to the other instances through
 * RabbitMQ. A subscribe that passed its membership check just before the change committed is caught by
 * a re-check once the broker has registered it ({@link #revokeSubscription}).
 */
@Service
public class GroupSubscriptionRevocationService {

    private static final Logger logger = LoggerFactory.getLogger(GroupSubscriptionRevocationService.class);

    private final CustomRabbitMQBrokerHandler brokerHandler;
    private final ObjectProvider<SimpleBrokerMessageHandler> simpleBroker;

    /**
     * The in-memory broker is looked up on use: it is built by the WebSocket configuration, which needs the
     * interceptors that depend on this service.
     */
    public GroupSubscriptionRevocationService(
            CustomRabbitMQBrokerHandler brokerHandler,
            ObjectProvider<SimpleBrokerMessageHandler> simpleBroker) {
        this.brokerHandler = brokerHandler;
        this.simpleBroker = simpleBroker;
    }

    /**
     * Ends the user's subscriptions to the group on every instance. Must run after the change has committed, so a
     * later re-check of the subscribe race sees it.
     */
    public void revoke(Long groupId, String username) {
        Long safeGroupId = Objects.requireNonNull(groupId, "groupId must not be null");
        String safeUsername = Objects.requireNonNull(username, "username must not be null");
        // A local failure propagates: the caller must not go on as if the user's subscriptions had ended here.
        revokeLocal(safeGroupId, safeUsername);
        // A failed send is logged, as for other cross-instance publishes, so the caller's remaining notifications
        // still go out. The other instances then keep the user's subscriptions until they disconnect.
        try {
            brokerHandler.publishGroupAccessRevocation(safeGroupId, safeUsername);
        } catch (Exception e) {
            logger.error("[revoke] Failed to send the revocation of groupId={} for user={} to other instances",
                    safeGroupId, safeUsername, e);
        }
    }

    /**
     * Ends the user's subscriptions to the group on this instance only. Used for revocations from other instances.
     */
    public void revokeLocal(Long groupId, String username) {
        List<LocalSubscription> found = brokerHandler.findUserSubscriptions(username, "/topic/group." + groupId);
        // Out of the in-memory broker first: the RabbitMQ cleanup that follows can fail, and must not leave the
        // subscription delivering. handleUnsubscribe removes each one at most once, so a concurrent UNSUBSCRIBE
        // cannot count it twice.
        found.forEach(this::unregisterFromBroker);
        found.forEach(subscription -> brokerHandler.handleUnsubscribe(subscription.sessionId(),
                subscription.subscriptionId()));
        logger.debug("[revokeLocal] Ended {} subscription(s) of user={} to groupId={}", found.size(), username, groupId);
    }

    /**
     * Ends one local subscription, for a subscribe whose user lost access after it passed its check.
     */
    public void revokeSubscription(String sessionId, String subscriptionId) {
        // Out of the in-memory broker before the RabbitMQ cleanup, which can fail.
        unregisterFromBroker(new LocalSubscription(sessionId, subscriptionId));
        brokerHandler.handleUnsubscribe(sessionId, subscriptionId);
        logger.debug("[revokeSubscription] Ended subscription sessionId={}, subscriptionId={}", sessionId,
                subscriptionId);
    }

    /**
     * Removes the subscription from the in-memory broker, as an UNSUBSCRIBE frame from the client would.
     */
    private void unregisterFromBroker(LocalSubscription subscription) {
        SimpMessageHeaderAccessor accessor = SimpMessageHeaderAccessor.create(SimpMessageType.UNSUBSCRIBE);
        accessor.setSessionId(subscription.sessionId());
        accessor.setSubscriptionId(subscription.subscriptionId());
        simpleBroker.getObject().getSubscriptionRegistry()
                .unregisterSubscription(MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders()));
    }
}
