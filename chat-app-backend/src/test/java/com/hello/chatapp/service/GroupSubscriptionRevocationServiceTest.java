package com.hello.chatapp.service;

import com.hello.chatapp.config.CustomRabbitMQBrokerHandler;
import com.hello.chatapp.config.CustomRabbitMQBrokerHandler.LocalSubscription;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.broker.SimpleBrokerMessageHandler;
import org.springframework.messaging.simp.broker.SubscriptionRegistry;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for ending a user's group subscriptions on the server.
 */
@ExtendWith(MockitoExtension.class)
class GroupSubscriptionRevocationServiceTest {

    @Mock
    private CustomRabbitMQBrokerHandler brokerHandler;

    @Mock
    private ObjectProvider<SimpleBrokerMessageHandler> simpleBrokerProvider;

    @Mock
    private SimpleBrokerMessageHandler simpleBroker;

    @Mock
    private SubscriptionRegistry subscriptionRegistry;

    private GroupSubscriptionRevocationService service;

    @BeforeEach
    void setUp() {
        lenient().when(simpleBrokerProvider.getObject()).thenReturn(simpleBroker);
        lenient().when(simpleBroker.getSubscriptionRegistry()).thenReturn(subscriptionRegistry);
        service = new GroupSubscriptionRevocationService(brokerHandler, simpleBrokerProvider);
    }

    /**
     * Every local subscription of the user to the group is removed from the broker, on all of their sessions,
     * and the revocation is sent to the other instances.
     */
    @Test
    void revoke_removesEveryLocalSubscriptionAndNotifiesOtherInstances() {
        when(brokerHandler.findUserSubscriptions("bob", "/topic/group.7")).thenReturn(List.of(
                new LocalSubscription("session-1", "sub-a"),
                new LocalSubscription("session-2", "sub-b")));

        service.revoke(7L, "bob");

        assertThat(unregistered(2)).containsExactly("session-1/sub-a", "session-2/sub-b");
        verify(brokerHandler).handleUnsubscribe("session-1", "sub-a");
        verify(brokerHandler).handleUnsubscribe("session-2", "sub-b");
        verify(brokerHandler).publishGroupAccessRevocation(7L, "bob");
    }

    /**
     * A failed send to the other instances does not fail the revocation, whose local part is done.
     */
    @Test
    void revoke_endsLocalSubscriptionsAndReturnsWhenSendToOtherInstancesFails() {
        when(brokerHandler.findUserSubscriptions("bob", "/topic/group.7"))
                .thenReturn(List.of(new LocalSubscription("session-1", "sub-a")));
        doThrow(new RuntimeException("RabbitMQ down")).when(brokerHandler).publishGroupAccessRevocation(7L, "bob");

        service.revoke(7L, "bob");

        assertThat(unregistered(1)).containsExactly("session-1/sub-a");
        verify(brokerHandler).handleUnsubscribe("session-1", "sub-a");
    }

    /**
     * A failing RabbitMQ cleanup does not leave the subscriptions in the broker: they are removed from it first.
     */
    @Test
    void revokeLocal_removesFromBrokerEvenWhenRabbitMqCleanupFails() {
        when(brokerHandler.findUserSubscriptions("bob", "/topic/group.7")).thenReturn(List.of(
                new LocalSubscription("session-1", "sub-a"),
                new LocalSubscription("session-2", "sub-b")));
        doThrow(new RuntimeException("RabbitMQ down")).when(brokerHandler).handleUnsubscribe("session-1", "sub-a");

        assertThatThrownBy(() -> service.revokeLocal(7L, "bob")).hasMessage("RabbitMQ down");

        assertThat(unregistered(2)).containsExactly("session-1/sub-a", "session-2/sub-b");
    }

    /**
     * A revocation from another instance is applied here and not sent on again.
     */
    @Test
    void revokeLocal_doesNotNotifyOtherInstances() {
        when(brokerHandler.findUserSubscriptions("bob", "/topic/group.7"))
                .thenReturn(List.of(new LocalSubscription("session-1", "sub-a")));

        service.revokeLocal(7L, "bob");

        assertThat(unregistered(1)).containsExactly("session-1/sub-a");
        verify(brokerHandler, never()).publishGroupAccessRevocation(any(), any());
    }

    /**
     * One subscription ends both in the broker and in the RabbitMQ binding count.
     */
    @Test
    void revokeSubscription_unsubscribesFromBrokerAndBindings() {
        service.revokeSubscription("session-1", "sub-a");

        verify(brokerHandler).handleUnsubscribe("session-1", "sub-a");
        assertThat(unregistered(1)).containsExactly("session-1/sub-a");
    }

    /**
     * A failing RabbitMQ cleanup does not leave the one subscription in the broker.
     */
    @Test
    void revokeSubscription_removesFromBrokerEvenWhenRabbitMqCleanupFails() {
        doThrow(new RuntimeException("RabbitMQ down")).when(brokerHandler).handleUnsubscribe("session-1", "sub-a");

        assertThatThrownBy(() -> service.revokeSubscription("session-1", "sub-a")).hasMessage("RabbitMQ down");

        assertThat(unregistered(1)).containsExactly("session-1/sub-a");
    }

    /** The session and subscription ids of the UNSUBSCRIBE messages given to the broker's registry. */
    private List<String> unregistered(int count) {
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Message<?>> captor = ArgumentCaptor.forClass(Message.class);
        verify(subscriptionRegistry, times(count)).unregisterSubscription(captor.capture());
        return captor.getAllValues().stream()
                .map(SimpMessageHeaderAccessor::wrap)
                .peek(accessor -> assertThat(accessor.getMessageType()).isEqualTo(SimpMessageType.UNSUBSCRIBE))
                .map(accessor -> accessor.getSessionId() + "/" + accessor.getSubscriptionId())
                .toList();
    }
}
