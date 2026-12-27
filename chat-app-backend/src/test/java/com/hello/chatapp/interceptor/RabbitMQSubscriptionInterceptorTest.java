package com.hello.chatapp.interceptor;

import com.hello.chatapp.config.CustomRabbitMQBrokerHandler;
import com.hello.chatapp.model.SessionUser;
import org.junit.jupiter.api.Test;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.socket.WebSocketHandler;

import java.util.HashMap;
import java.util.Map;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/** Unit tests for {@link RabbitMQSubscriptionInterceptor}. */
class RabbitMQSubscriptionInterceptorTest {

    private final CustomRabbitMQBrokerHandler brokerHandler = mock(CustomRabbitMQBrokerHandler.class);
    private final RabbitMQSubscriptionInterceptor interceptor = new RabbitMQSubscriptionInterceptor(brokerHandler);

    /**
     * A subscription is tracked under the username that the handshake copied from the HTTP session. Without it, a kick
     * could not find the subscriptions to end.
     */
    @Test
    void subscribe_afterHandshake_isTrackedUnderTheUsername() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.getSession().setAttribute(SessionUser.ATTRIBUTE, new SessionUser(1L, "alice"));
        Map<String, Object> webSocketAttributes = new HashMap<>();
        new WebSocketHandshakeInterceptor().beforeHandshake(new ServletServerHttpRequest(request),
                mock(ServerHttpResponse.class), mock(WebSocketHandler.class), webSocketAttributes);

        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        accessor.setSessionId("session-1");
        accessor.setSubscriptionId("sub-0");
        accessor.setDestination("/topic/group.1");
        accessor.setSessionAttributes(webSocketAttributes);
        accessor.setLeaveMutable(true);
        interceptor.preSend(
                MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders()), mock(MessageChannel.class));

        verify(brokerHandler).handleSubscribe("session-1", "sub-0", "/topic/group.1", "alice");
    }
}
