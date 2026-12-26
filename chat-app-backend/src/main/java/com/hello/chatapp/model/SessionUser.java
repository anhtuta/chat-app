package com.hello.chatapp.model;

import com.hello.chatapp.entity.User;

import java.io.Serializable;
import java.util.Objects;

/**
 * The logged-in user as kept in the HTTP session (Redis) and in the WebSocket session. It holds only what identifies
 * the account; {@code CurrentUserService} loads the rest from the database (record 58).
 *
 * @param id user id
 * @param username username, which cannot be changed
 */
public record SessionUser(Long id, String username) implements Serializable {

    /** Name of the attribute in both sessions. */
    public static final String ATTRIBUTE = "user";

    private static final long serialVersionUID = 1L;

    /**
     * Returns the session form of a saved user.
     */
    public static SessionUser of(User user) {
        return new SessionUser(Objects.requireNonNull(user.getId()), user.getUsername());
    }
}
