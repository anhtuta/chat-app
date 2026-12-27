package com.hello.chatapp.controller;

import com.hello.chatapp.constant.GroupPermission;
import com.hello.chatapp.dto.MessageResponse;
import com.hello.chatapp.dto.UpdateMessageRequest;
import com.hello.chatapp.entity.Group;
import com.hello.chatapp.entity.User;
import com.hello.chatapp.exception.BadRequestException;
import com.hello.chatapp.service.CurrentUserService;
import com.hello.chatapp.service.GroupAuthorizationService;
import com.hello.chatapp.service.MessageHistoryService;
import com.hello.chatapp.service.MessageModerationService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.NonNull;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/messages")
public class MessageController {

    private final GroupAuthorizationService groupAuthorizationService;
    private final MessageHistoryService messageHistoryService;
    private final MessageModerationService messageModerationService;
    private final CurrentUserService currentUserService;

    public MessageController(GroupAuthorizationService groupAuthorizationService,
            MessageHistoryService messageHistoryService,
            MessageModerationService messageModerationService,
            CurrentUserService currentUserService) {
        this.groupAuthorizationService = groupAuthorizationService;
        this.messageHistoryService = messageHistoryService;
        this.messageModerationService = messageModerationService;
        this.currentUserService = currentUserService;
    }

    /**
     * Returns a page of public history. The legacy classic.html sends no size, so the default is the maximum.
     */
    @GetMapping("/public")
    public List<MessageResponse> getPublicMessages(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant beforeTimestamp,
            @RequestParam(required = false) Long beforeId,
            @RequestParam(defaultValue = "100") int size) {
        fakeDelay();
        requireCompleteCursor(beforeTimestamp, beforeId);

        return messageHistoryService.getPublicMessages(beforeTimestamp, beforeId, clampPageSize(size));
    }

    /**
     * Returns a page of a group's history to a member who may read it.
     */
    @GetMapping("/groups/{groupId}")
    public ResponseEntity<List<MessageResponse>> getGroupMessages(
            @PathVariable @NonNull Long groupId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant beforeTimestamp,
            @RequestParam(required = false) Long beforeId,
            @RequestParam(defaultValue = "10") int size,
            HttpSession session) {
        fakeDelay();

        User user = getAuthenticatedUser(session);
        Group group = groupAuthorizationService.requirePermission(user, groupId, GroupPermission.READ_MESSAGES);

        requireCompleteCursor(beforeTimestamp, beforeId);

        return ResponseEntity.ok(messageHistoryService.getGroupMessages(
                group, beforeTimestamp, beforeId, clampPageSize(size)));
    }

    @PatchMapping("/{messageId}")
    public ResponseEntity<MessageResponse> editMessage(
            @PathVariable Long messageId,
            @Valid @RequestBody UpdateMessageRequest request,
            HttpSession session) {
        return ResponseEntity.ok(messageModerationService.editMessage(
                getAuthenticatedUser(session),
                messageId,
                request.getContent()));
    }

    @DeleteMapping("/{messageId}")
    public ResponseEntity<MessageResponse> deleteMessage(@PathVariable Long messageId, HttpSession session) {
        return ResponseEntity.ok(messageModerationService.deleteMessage(getAuthenticatedUser(session), messageId));
    }

    private User getAuthenticatedUser(HttpSession session) {
        return currentUserService.requireUser(session);
    }

    /**
     * Rejects a request that sends only one half of the pagination cursor.
     */
    private void requireCompleteCursor(Instant beforeTimestamp, Long beforeId) {
        if ((beforeTimestamp != null) != (beforeId != null)) {
            throw new BadRequestException("Both beforeTimestamp and beforeId are required when using cursor pagination");
        }
    }

    /**
     * Limits the page size to 1-100.
     */
    private int clampPageSize(int size) {
        return Math.min(Math.max(size, 1), 100);
    }

    private void fakeDelay() {
        try {
            Thread.sleep(500);
        } catch (InterruptedException e) {
            e.printStackTrace();
        }
    }
}
