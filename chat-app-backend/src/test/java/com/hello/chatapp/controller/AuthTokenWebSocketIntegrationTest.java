package com.hello.chatapp.controller;

import com.hello.chatapp.config.CustomRabbitMQBrokerHandler;
import com.hello.chatapp.config.WebSocketConfig;
import com.hello.chatapp.entity.User;
import com.hello.chatapp.interceptor.RabbitMQSubscriptionInterceptor;
import com.hello.chatapp.interceptor.WebSocketSecurityChannelInterceptor;
import com.hello.chatapp.repository.UserRepository;
import com.hello.chatapp.service.GroupAuthorizationService;
import com.hello.chatapp.service.GroupService;
import com.hello.chatapp.service.GroupSubscriptionRevocationService;
import com.hello.chatapp.support.IsolatedH2DataSourceSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.NonNull;
import org.springframework.messaging.converter.StringMessageConverter;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

import java.lang.reflect.Type;
import java.time.Duration;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

/**
 * Opens the WebSocket the way a native app does: the raw endpoint, with the session token in a request header
 * (AUTH-037, record 52). It needs a real port, because MockMvc cannot upgrade a connection. Sessions are kept in memory
 * instead of Redis, and RabbitMQ is mocked.
 */
@SpringBootTest(
        classes = AuthTokenWebSocketIntegrationTest.TestApp.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class AuthTokenWebSocketIntegrationTest {

    private static final String MODE = "X-Auth-Mode";
    private static final String TOKEN = "X-Auth-Token";
    private static final String PASSWORD = "correct-password";
    private static final String PUBLIC_TOPIC = "/topic/public";

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private SimpMessagingTemplate messagingTemplate;

    @MockitoBean
    private GroupService groupService;

    @MockitoBean
    private GroupAuthorizationService groupAuthorizationService;

    @MockitoBean
    private GroupSubscriptionRevocationService groupSubscriptionRevocationService;

    @MockitoBean
    private CustomRabbitMQBrokerHandler rabbitMQBrokerHandler;

    @LocalServerPort
    private int port;

    private final WebSocketStompClient client = new WebSocketStompClient(new StandardWebSocketClient());

    private User user;
    private String token;

    /**
     * Gives the context its own database.
     */
    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        IsolatedH2DataSourceSupport.register(registry, AuthTokenWebSocketIntegrationTest.class);
    }

    /**
     * Precondition of AUTH-037: user A is logged in with a token.
     */
    @BeforeEach
    void logIn() {
        String username = "user_" + UUID.randomUUID().toString().replace("-", "");
        user = userRepository.save(new User(username, passwordEncoder.encode(PASSWORD), "User A"));
        HttpHeaders headers = new HttpHeaders();
        headers.set(MODE, "token");
        ResponseEntity<String> response = restTemplate.postForEntity("/api/auth/login",
                new HttpEntity<>(Map.of("username", username, "password", PASSWORD), headers), String.class);
        token = response.getHeaders().getFirst(TOKEN);
        assertThat(token).isNotBlank();
        client.setMessageConverter(new StringMessageConverter());
    }

    /**
     * Closes the connections a test left open.
     */
    @AfterEach
    void stopClient() {
        client.stop();
    }

    /**
     * AUTH-037 steps 1 and 2: the token opens the connection and the frames are accepted as A.
     */
    @Test
    void auth037_token_connectsAndSubscribes() throws Exception {
        // Step 1. Open the raw WebSocket endpoint with both headers. Expected: it opens and CONNECT is accepted.
        StompSession session = connect(token);
        assertThat(session.isConnected()).isTrue();

        // Step 2. Subscribe to the public chat. Expected: accepted as A, and messages arrive.
        Queue<String> received = new ConcurrentLinkedQueue<>();
        session.subscribe(PUBLIC_TOPIC, collectInto(received));
        verify(rabbitMQBrokerHandler, timeout(5000))
                .handleSubscribe(anyString(), anyString(), eq(PUBLIC_TOPIC), eq(user.getUsername()));
        // The broker registers a subscription asynchronously, so publish until a message arrives.
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            messagingTemplate.convertAndSend(PUBLIC_TOPIC, "hello");
            assertThat(received).contains("hello");
        });
        session.disconnect();
    }

    /**
     * AUTH-037 step 3: an unknown token cannot open the connection.
     */
    @Test
    void auth037_unknownToken_isRefused() {
        // Step 3. Open the endpoint with a token that has no session. Expected: 401.
        assertThatThrownBy(() -> connect(UUID.randomUUID().toString())).hasStackTraceContaining("[401]");
    }

    /**
     * Opens the raw WebSocket endpoint with the mode and token headers, and waits up to 10 seconds for the STOMP
     * connection.
     */
    private StompSession connect(String sessionToken) throws Exception {
        WebSocketHttpHeaders headers = new WebSocketHttpHeaders();
        headers.set(MODE, "token");
        headers.set(TOKEN, sessionToken);
        return client.connectAsync("ws://localhost:" + port + "/ws/websocket", headers,
                new StompSessionHandlerAdapter() {
                }).get(10, TimeUnit.SECONDS);
    }

    /**
     * A handler that adds the text of every received message to the queue.
     */
    private StompFrameHandler collectInto(Queue<String> received) {
        return new StompFrameHandler() {
            @Override
            @NonNull
            public Type getPayloadType(@NonNull StompHeaders headers) {
                return String.class;
            }

            @Override
            public void handleFrame(@NonNull StompHeaders headers, Object payload) {
                received.add((String) payload);
            }
        };
    }

    /**
     * The auth application with the WebSocket endpoint and its interceptors.
     */
    @Configuration
    @Import({
            AuthSessionIntegrationTest.TestApp.class,
            WebSocketConfig.class,
            WebSocketSecurityChannelInterceptor.class,
            RabbitMQSubscriptionInterceptor.class
    })
    static class TestApp {
    }
}
