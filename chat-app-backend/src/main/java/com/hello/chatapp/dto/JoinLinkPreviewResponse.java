package com.hello.chatapp.dto;

import com.hello.chatapp.constant.JoinLinkStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * What a join link leads to, shown before joining and without login.
 * Expired and revoked links carry only {@code status}, because they no longer give access to the group.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class JoinLinkPreviewResponse {
    private JoinLinkStatus status;
    private String groupName;
    private String description;
    private Long memberCount;
    private Integer maxMembers;
    private String createdByFullname;
    private Instant expiresAt;
}
