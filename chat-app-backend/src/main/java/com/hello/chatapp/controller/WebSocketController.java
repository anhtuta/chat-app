package com.hello.chatapp.controller;

import com.hello.chatapp.config.CustomRabbitMQBrokerHandler;
import com.hello.chatapp.constant.GroupPermission;
import com.hello.chatapp.dto.GroupSummaryUpdate;
import com.hello.chatapp.dto.MessageRequest;
import com.hello.chatapp.dto.MessageResponse;
import com.hello.chatapp.entity.Group;
import com.hello.chatapp.entity.Message;
import com.hello.chatapp.entity.User;
import com.hello.chatapp.service.CurrentUserService;
import com.hello.chatapp.service.GroupAuthorizationService;
import com.hello.chatapp.service.GroupSummaryUpdatePublisher;
import com.hello.chatapp.service.MessageService;
import com.hello.chatapp.service.RealtimeMessageDeliveryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.lang.NonNull;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.handler.annotation.SendTo;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.stereotype.Controller;

import java.util.Objects;

@Controller
public class WebSocketController {

    private static final Logger logger = LoggerFactory.getLogger(WebSocketController.class);

    private final GroupAuthorizationService groupAuthorizationService;
    private final CustomRabbitMQBrokerHandler rabbitMQBrokerHandler;
    private final RealtimeMessageDeliveryService realtimeMessageDeliveryService;
    private final MessageService messageService;
    private final GroupSummaryUpdatePublisher groupSummaryUpdatePublisher;
    private final CurrentUserService currentUserService;

    public WebSocketController(GroupAuthorizationService groupAuthorizationService,
            CustomRabbitMQBrokerHandler rabbitMQBrokerHandler,
            RealtimeMessageDeliveryService realtimeMessageDeliveryService,
            MessageService messageService,
            GroupSummaryUpdatePublisher groupSummaryUpdatePublisher,
            CurrentUserService currentUserService) {
        this.groupAuthorizationService = groupAuthorizationService;
        this.rabbitMQBrokerHandler = rabbitMQBrokerHandler;
        this.realtimeMessageDeliveryService = realtimeMessageDeliveryService;
        this.messageService = messageService;
        this.groupSummaryUpdatePublisher = groupSummaryUpdatePublisher;
        this.currentUserService = currentUserService;
    }

    @MessageMapping("/chat.send")
    @SendTo("/topic/public")
    @NonNull
    public MessageResponse sendPublicMessage(@Payload @NonNull MessageRequest request,
            SimpMessageHeaderAccessor headerAccessor) {
        User user = getUserFromSession(headerAccessor);
        Message savedMessage = messageService.savePublicMessage(user, request.getContent());
        MessageResponse response = Objects.requireNonNull(MessageResponse.fromMessage(savedMessage));

        // Publish to RabbitMQ for cross-instance distribution
        // SimpleBroker will handle local delivery via @SendTo
        rabbitMQBrokerHandler.publishToRabbitMQ("/topic/public", response);

        return response;
    }

    @MessageMapping("/group.send")
    @NonNull
    public MessageResponse sendGroupMessage(@Payload @NonNull MessageRequest request,
            SimpMessageHeaderAccessor headerAccessor) {
        logger.debug("[sendGroupMessage] request={}", request);
        User user = getUserFromSession(headerAccessor);
        Group group = validateGroup(request.getGroupId(), user);
        String destination = "/topic/group." + group.getId();
        Message savedMessage = messageService.saveGroupMessage(group, user, request.getContent());
        MessageResponse response = Objects.requireNonNull(MessageResponse.fromMessage(savedMessage));

        realtimeMessageDeliveryService.publish(destination, response);

        // Buffer group-summary updates per group before fan-out so active chats
        // coalesce to at most one personal-topic publish per buffer interval.
        pushGroupSummaryUpdate(group, savedMessage);

        return response;
    }

    /**
     * Pushes a lightweight group-summary update through the buffered publisher,
     * which later fans out to every member via their personal WebSocket topic.
     * The frontend uses this to refresh the sidebar in real time.
     */
    private void pushGroupSummaryUpdate(Group group, Message savedMessage) {
        Long groupId = Objects.requireNonNull(group.getId());
        String preview = MessageService.buildLatestMessagePreview(savedMessage);
        groupSummaryUpdatePublisher.publishToGroupMembers(
                groupId,
                GroupSummaryUpdate.fromMessage(groupId, savedMessage, preview));
    }

    /**
     * Loads the user of the WebSocket session.
     * WebSocketHandshakeInterceptor copied their id from the HTTP session during the handshake.
     * 
     * @throws SecurityException if the session has no user, or the account no longer exists
     */
    private User getUserFromSession(SimpMessageHeaderAccessor headerAccessor) throws SecurityException {
        return currentUserService.findUser(headerAccessor.getSessionAttributes())
                .orElseThrow(() -> new SecurityException("User is not authenticated. Please reconnect."));
    }

    /**
     * Validates that a group exists and that the user is a member of the group.
     * 
     * @throws IllegalArgumentException if the group ID is null
     */
    private Group validateGroup(Long groupId, User user) {
        if (groupId == null) {
            throw new IllegalArgumentException("Group ID is required for group messages");
        }
        return groupAuthorizationService.requireActivePermission(user, groupId, GroupPermission.SEND_MESSAGES);
    }
}
