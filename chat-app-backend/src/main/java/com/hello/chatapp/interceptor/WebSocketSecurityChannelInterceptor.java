package com.hello.chatapp.interceptor;

import com.hello.chatapp.config.CustomRabbitMQBrokerHandler;
import com.hello.chatapp.constant.GroupPermission;
import com.hello.chatapp.constant.MessageType;
import com.hello.chatapp.dto.MessageResponse;
import com.hello.chatapp.entity.Message;
import com.hello.chatapp.entity.User;
import com.hello.chatapp.exception.BadRequestException;
import com.hello.chatapp.exception.ForbiddenException;
import com.hello.chatapp.exception.NotFoundException;
import com.hello.chatapp.model.SessionUser;
import com.hello.chatapp.service.CurrentUserService;
import com.hello.chatapp.service.GroupAuthorizationService;
import com.hello.chatapp.service.GroupSubscriptionRevocationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.lang.NonNull;
import org.springframework.lang.Nullable;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageHandler;
import org.springframework.messaging.simp.SimpMessageSendingOperations;
import org.springframework.messaging.simp.broker.SimpleBrokerMessageHandler;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.ExecutorChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Channel interceptor that validates WebSocket messages come from authenticated users.
 * Also validates that users can only subscribe to groups they are members of, and only send to {@code /app/...}.
 * Once the broker has registered a group subscription, membership is checked again (see
 * {@link #afterMessageHandled}).
 */
@Component
public class WebSocketSecurityChannelInterceptor implements ChannelInterceptor, ExecutorChannelInterceptor {

    private static final Logger logger = LoggerFactory.getLogger(WebSocketSecurityChannelInterceptor.class);

    private static final String UNSUPPORTED_SUBSCRIPTION = "Unsupported subscription destination";

    /** Wildcards of Spring's {@code AntPathMatcher} and of RabbitMQ topic bindings. */
    private static final Pattern PATTERN_CHARACTERS = Pattern.compile("[*?#{}]");

    private static final String GROUP_TOPIC_PREFIX = "/topic/group.";

    @Autowired
    @Lazy
    private SimpMessageSendingOperations messagingTemplate;

    @Autowired
    private CustomRabbitMQBrokerHandler rabbitMQBrokerHandler;

    @Autowired
    private GroupAuthorizationService groupAuthorizationService;

    @Autowired
    private GroupSubscriptionRevocationService groupSubscriptionRevocationService;

    @Autowired
    private CurrentUserService currentUserService;

    @Override
    public org.springframework.messaging.Message<?> preSend(@NonNull org.springframework.messaging.Message<?> message,
            @NonNull MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);

        if (accessor != null) {
            StompCommand command = accessor.getCommand();

            // Skip processing for:
            // 1. Null commands (heartbeat messages are often empty frames without commands)
            // 2. MESSAGE commands (outbound messages from server to clients)
            if (command == null || StompCommand.MESSAGE.equals(command)) {
                return message;
            }

            // Log meaningful STOMP commands (skip heartbeats which have null command)
            logger.debug("[preSend] message: {}, STOMP command: {}, destination: {}", new String((byte[]) message.getPayload()),
                    command, accessor.getDestination());

            // Validate authentication for inbound client commands (CONNECT, SUBSCRIBE, SEND, etc.)
            validateAuthentication(accessor);

            // For CONNECT command, also send join notification
            if (StompCommand.CONNECT.equals(command)) {
                handleConnect(loadUser(accessor));
            }

            // For SUBSCRIBE command, validate group membership if subscribing to a group topic
            if (StompCommand.SUBSCRIBE.equals(command)) {
                validateSubscription(accessor, loadUser(accessor));
            }

            // For SEND command, only allow the destinations handled by our controllers
            if (StompCommand.SEND.equals(command)) {
                validateSend(accessor);
            }
        }

        return message;
    }

    /**
     * Runs after the in-memory broker has registered a SUBSCRIBE to a group topic, and ends the subscription if the
     * user is no longer allowed to read the group. A kick, ban or leave that commits after
     * {@link #validateSubscription} passed, but before the subscription existed, finds nothing to revoke; this check
     * catches it. If the check still sees the user as a member, any later revocation finds the subscription.
     */
    @Override
    public void afterMessageHandled(@NonNull org.springframework.messaging.Message<?> message,
            @NonNull MessageChannel channel, @NonNull MessageHandler handler, @Nullable Exception ex) {
        if (ex != null || !(handler instanceof SimpleBrokerMessageHandler)) {
            return;
        }
        StompHeaderAccessor accessor = StompHeaderAccessor.wrap(message);
        String destination = accessor.getDestination();
        if (!StompCommand.SUBSCRIBE.equals(accessor.getCommand())
                || destination == null
                || !destination.startsWith(GROUP_TOPIC_PREFIX)) {
            return;
        }
        // preSend already refused a destination whose group id does not parse.
        Long groupId = Long.parseLong(destination.substring(GROUP_TOPIC_PREFIX.length()));
        try {
            groupAuthorizationService.requireActivePermission(
                    loadUser(accessor), groupId, GroupPermission.READ_MESSAGES);
        } catch (NotFoundException | ForbiddenException | BadRequestException | SecurityException e) {
            logger.debug("[afterMessageHandled] Access to groupId={} revoked during subscribe: {}", groupId,
                    e.getMessage());
            groupSubscriptionRevocationService.revokeSubscription(accessor.getSessionId(), accessor.getSubscriptionId());
        }
    }

    /**
     * Handles STOMP CONNECT command by sending a join notification.
     * User is already validated at this point.
     * Note: System messages are not saved to database, only sent to clients.
     */
    private void handleConnect(User user) {
        Message joinMessage = new Message(user, "[SYSTEM] " + user.getUsername() + " connected");
        joinMessage.setMessageType(MessageType.SYSTEM);
        MessageResponse response = Objects.requireNonNull(MessageResponse.fromMessage(joinMessage));
        messagingTemplate.convertAndSend("/topic/public", response);
        rabbitMQBrokerHandler.publishToRabbitMQ("/topic/public", response);
    }

    /**
     * Validates that the user is authenticated (the WebSocket session has a {@link SessionUser}).
     * Throws SecurityException if not. Runs on every frame, so it does not query the database.
     * Note: we do NOT check if the user belongs to any group here; that is done in validateSubscription().
     */
    private void validateAuthentication(StompHeaderAccessor accessor) {
        logger.debug("[Start validateAuthentication] Session attributes: {}", accessor.getSessionAttributes());
        Map<String, Object> sessionAttributes = accessor.getSessionAttributes();

        if (sessionAttributes == null) {
            throw new SecurityException("Session attributes not found. Please reconnect.");
        }

        if (!(sessionAttributes.get(SessionUser.ATTRIBUTE) instanceof SessionUser)) {
            throw new SecurityException("User is not authenticated. Please login and reconnect.");
        }
    }

    /**
     * Loads the user of the WebSocket session. Throws SecurityException if the account no longer exists.
     */
    private User loadUser(StompHeaderAccessor accessor) {
        return currentUserService.findUser(accessor.getSessionAttributes()).orElseThrow(
                () -> new SecurityException("User is not authenticated. Please login and reconnect."));
    }

    /**
     * Allows clients to send only to {@code /app/...}. A frame sent straight to a topic would reach its
     * subscribers without any permission check. Server publishes don't pass through this interceptor.
     */
    private void validateSend(StompHeaderAccessor accessor) {
        String destination = accessor.getDestination();
        if (destination == null || !destination.startsWith("/app/")) {
            throw new SecurityException("Unsupported send destination");
        }
    }

    /**
     * Allows only the known topics: the public chat, groups the user is a member of, and the user's own
     * group updates. Everything else is refused.
     * Pattern characters are refused first, because the brokers match them as wildcards even when they come
     * from a username. See docs/records/bugs/47_WILDCARD_USERNAME_SIDEBAR_SUBSCRIPTION.md.
     */
    private void validateSubscription(StompHeaderAccessor accessor, User user) {
        logger.debug("[Start validateSubscription] User: {}", user);
        String destination = accessor.getDestination();

        if (destination == null || PATTERN_CHARACTERS.matcher(destination).find()) {
            throw new SecurityException(UNSUPPORTED_SUBSCRIPTION);
        }

        // Allow subscription to public chat
        if ("/topic/public".equals(destination)) {
            return;
        }

        // Check if subscribing to a group topic (format: /topic/group.{groupId})
        if (destination.startsWith("/topic/group.")) {
            try {
                // Extract group ID from destination (e.g., "/topic/group.1" -> "1")
                String groupIdStr = destination.substring("/topic/group.".length());
                Long groupId = Long.parseLong(groupIdStr);

                groupAuthorizationService.requireActivePermission(user, groupId, GroupPermission.READ_MESSAGES);
            } catch (NumberFormatException e) {
                throw new SecurityException("Invalid group topic format");
            } catch (NotFoundException | ForbiddenException | BadRequestException e) {
                throw new SecurityException(e.getMessage());
            }
            return;
        }

        String topicUsername = CustomRabbitMQBrokerHandler.extractGroupUpdatesUsername(destination)
                .orElseThrow(() -> new SecurityException(UNSUPPORTED_SUBSCRIPTION));
        try {
            groupAuthorizationService.requireUserTopicAccess(user, topicUsername);
        } catch (ForbiddenException e) {
            throw new SecurityException(e.getMessage());
        }
    }
}
