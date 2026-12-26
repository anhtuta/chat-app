package com.hello.chatapp.controller;

import com.hello.chatapp.config.CustomRabbitMQBrokerHandler;
import com.hello.chatapp.constant.GroupPermission;
import com.hello.chatapp.constant.MessageType;
import com.hello.chatapp.dto.MessageRequest;
import com.hello.chatapp.dto.MessageResponse;
import com.hello.chatapp.entity.Group;
import com.hello.chatapp.entity.Message;
import com.hello.chatapp.entity.User;
import com.hello.chatapp.model.SessionUser;
import com.hello.chatapp.service.CurrentUserService;
import com.hello.chatapp.service.GroupAuthorizationService;
import com.hello.chatapp.service.GroupSummaryUpdatePublisher;
import com.hello.chatapp.service.MessageService;
import com.hello.chatapp.service.RealtimeMessageDeliveryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Unit tests for {@link WebSocketController}. */
@ExtendWith(MockitoExtension.class)
class WebSocketControllerTest {

    private static final String FAKE_NOTICE = "[SYSTEM] bob was banned";

    @Mock
    private GroupAuthorizationService groupAuthorizationService;
    @Mock
    private CustomRabbitMQBrokerHandler rabbitMQBrokerHandler;
    @Mock
    private RealtimeMessageDeliveryService realtimeMessageDeliveryService;
    @Mock
    private MessageService messageService;
    @Mock
    private GroupSummaryUpdatePublisher groupSummaryUpdatePublisher;

    @Mock
    private CurrentUserService currentUserService;

    @InjectMocks
    private WebSocketController controller;

    private User eve;
    private SimpMessageHeaderAccessor headerAccessor;

    @BeforeEach
    void setUp() {
        eve = new User("eve", "password", "Eve");
        eve.setId(7L);
        headerAccessor = SimpMessageHeaderAccessor.create();
        Map<String, Object> sessionAttributes = new HashMap<>();
        sessionAttributes.put(SessionUser.ATTRIBUTE, SessionUser.of(eve));
        headerAccessor.setSessionAttributes(sessionAttributes);
        when(currentUserService.findUser(sessionAttributes)).thenReturn(Optional.of(eve));
    }

    /**
     * MSG-031 step 1 (record 49): a text starting with [SYSTEM] sent to the group is saved and
     * published as a normal message from A. Precondition: user A (Eve) is in a group with user B.
     */
    @Test
    void msg031_sendGroupMessageWithSystemPrefix_savesAndPublishesNormalMessage() {
        Group group = new Group("team", eve);
        group.setId(1L);
        when(groupAuthorizationService.requireActivePermission(eve, 1L, GroupPermission.SEND_MESSAGES))
                .thenReturn(group);
        Message saved = new Message(eve, FAKE_NOTICE);
        saved.setId(100L);
        saved.setGroup(group);
        when(messageService.saveGroupMessage(group, eve, FAKE_NOTICE)).thenReturn(saved);

        // Step 1. A sends a text starting with [SYSTEM] to the group.
        MessageRequest request = new MessageRequest();
        request.setContent(FAKE_NOTICE);
        request.setGroupId(1L);
        MessageResponse response = controller.sendGroupMessage(request, headerAccessor);

        // Expected: it is saved, and published as a normal message from A.
        verify(messageService).saveGroupMessage(group, eve, FAKE_NOTICE);
        verify(realtimeMessageDeliveryService).publish(eq("/topic/group.1"), eq(response));
        verify(groupSummaryUpdatePublisher).publishToGroupMembers(eq(1L), any());
        assertThat(response.getId()).isEqualTo(100L);
        assertThat(response.getMessageType()).isEqualTo(MessageType.TEXT);
        assertThat(response.getUser().getUsername()).isEqualTo("eve");
    }

    /**
     * MSG-031 step 2 (record 49): a text starting with [SYSTEM] sent to the public chat is saved
     * and published as a normal message from A. Step 3 (edit) is covered by ChatMessageItem.test.tsx.
     */
    @Test
    void msg031_sendPublicMessageWithSystemPrefix_savesAndPublishesNormalMessage() {
        Message saved = new Message(eve, FAKE_NOTICE);
        saved.setId(101L);
        when(messageService.savePublicMessage(eve, FAKE_NOTICE)).thenReturn(saved);

        // Step 2. A sends a text starting with [SYSTEM] to the public chat.
        MessageRequest request = new MessageRequest();
        request.setContent(FAKE_NOTICE);
        MessageResponse response = controller.sendPublicMessage(request, headerAccessor);

        // Expected: it is saved, and published as a normal message from A.
        verify(messageService).savePublicMessage(eve, FAKE_NOTICE);
        verify(rabbitMQBrokerHandler).publishToRabbitMQ("/topic/public", response);
        assertThat(response.getId()).isEqualTo(101L);
        assertThat(response.getMessageType()).isEqualTo(MessageType.TEXT);
        assertThat(response.getUser().getUsername()).isEqualTo("eve");
    }
}
