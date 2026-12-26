package com.hello.chatapp.constant;

/**
 * What a join link can do right now, as shown on the invite preview.
 */
public enum JoinLinkStatus {
    ACTIVE,
    EXPIRED,
    REVOKED,
    /** The link is valid, but the group is at its member limit. */
    FULL
}
