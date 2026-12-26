package com.hello.chatapp.service;

import com.hello.chatapp.entity.User;
import com.hello.chatapp.exception.UnauthorizedException;
import com.hello.chatapp.model.SessionUser;
import com.hello.chatapp.repository.UserRepository;
import jakarta.servlet.http.HttpSession;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Optional;

/**
 * Loads the current state of the logged-in user, of whom the sessions keep only a {@link SessionUser}.
 */
@Service
public class CurrentUserService {

    private final UserRepository userRepository;

    public CurrentUserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    /**
     * Returns the user of an HTTP session.
     *
     * @throws UnauthorizedException if nobody is logged in, or the account no longer exists
     */
    public User requireUser(HttpSession session) {
        return findUser(session).orElseThrow(() -> new UnauthorizedException("User is not authenticated"));
    }

    /**
     * Returns the user of an HTTP session, or empty if nobody is logged in or the account no longer exists.
     */
    public Optional<User> findUser(HttpSession session) {
        return load(session.getAttribute(SessionUser.ATTRIBUTE));
    }

    /**
     * Returns the user of a WebSocket session, or empty if it has none or the account no longer exists.
     *
     * @param sessionAttributes attributes of the WebSocket session, if available
     */
    public Optional<User> findUser(@Nullable Map<String, Object> sessionAttributes) {
        return sessionAttributes == null ? Optional.empty() : load(sessionAttributes.get(SessionUser.ATTRIBUTE));
    }

    private Optional<User> load(@Nullable Object attribute) {
        return attribute instanceof SessionUser sessionUser
                ? userRepository.findById(sessionUser.id())
                : Optional.empty();
    }
}
