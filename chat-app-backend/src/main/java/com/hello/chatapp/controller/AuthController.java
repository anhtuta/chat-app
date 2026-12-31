package com.hello.chatapp.controller;

import com.hello.chatapp.dto.AuthCheckResponse;
import com.hello.chatapp.dto.AuthResponse;
import com.hello.chatapp.dto.UserRequest;
import com.hello.chatapp.entity.User;
import com.hello.chatapp.exception.BadRequestException;
import com.hello.chatapp.model.SessionUser;
import com.hello.chatapp.service.AuthService;
import com.hello.chatapp.service.CurrentUserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collections;

/**
 * HTTP endpoints for register, login, logout, and session auth checks.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final CurrentUserService currentUserService;

    @Autowired
    public AuthController(AuthService authService, CurrentUserService currentUserService) {
        this.authService = authService;
        this.currentUserService = currentUserService;
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody UserRequest request) {
        // Validate input
        validateUserRequest(request);

        User user = authService.register(request.getUsername(), request.getPassword());

        return ResponseEntity.ok(AuthResponse.builder()
                .success(true)
                .message("Registration successful")
                .username(user.getUsername())
                .fullname(user.getFullname())
                .build());
    }

    /**
     * Checks the credentials and logs the user in on the request's session, whose id changes if it already existed. The
     * client gets the new id in the session cookie, or in {@code X-Auth-Token} in token mode.
     */
    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(
            @Valid @RequestBody UserRequest request, HttpServletRequest httpRequest) {
        // Validate input
        validateUserRequest(request);

        User user = authService.login(request.getUsername(), request.getPassword());

        // Authenticate user with Spring Security
        authenticateUser(user, httpRequest);

        return ResponseEntity.ok(AuthResponse.builder()
                .success(true)
                .message("Login successful")
                .username(user.getUsername())
                .fullname(user.getFullname())
                .build());
    }

    @PostMapping("/logout")
    public ResponseEntity<AuthResponse> logout(HttpSession session) {
        // Clear SecurityContext
        SecurityContextHolder.clearContext();

        // Invalidate session
        session.invalidate();

        return ResponseEntity.ok(AuthResponse.builder()
                .success(true)
                .message("Logout successful")
                .build());
    }

    /**
     * Returns whether the current session belongs to an existing account, with its username and current fullname.
     * A deleted account counts as signed out: the protected endpoints refuse it, so the frontend must show the login.
     */
    @GetMapping("/check")
    public ResponseEntity<AuthCheckResponse> checkAuth(HttpSession session) {
        return ResponseEntity.ok(currentUserService.findUser(session)
                .map(user -> AuthCheckResponse.builder()
                        .authenticated(true)
                        .username(user.getUsername())
                        .fullname(user.getFullname())
                        .build())
                .orElseGet(() -> AuthCheckResponse.builder()
                        .authenticated(false)
                        .build()));
    }

    /**
     * Validates UserRequest input.
     * Throws BadRequestException if validation fails.
     */
    private void validateUserRequest(UserRequest request) {
        if (request.getUsername() == null || request.getUsername().trim().isEmpty()) {
            throw new BadRequestException("Username is required");
        }

        if (request.getPassword() == null || request.getPassword().trim().isEmpty()) {
            throw new BadRequestException("Password is required");
        }
    }

    /**
     * Logs the user in on the request's session. An existing session gets a new id, so an id that someone else knew or
     * planted before the login does not become a logged-in one (session fixation).
     */
    private void authenticateUser(User user, HttpServletRequest httpRequest) {
        if (httpRequest.getSession(false) != null) {
            httpRequest.changeSessionId();
        }
        HttpSession session = httpRequest.getSession();

        // Create authentication token
        Authentication authentication = new UsernamePasswordAuthenticationToken(
                user.getUsername(),
                null,
                Collections.singletonList(new SimpleGrantedAuthority("ROLE_USER")));

        // Set authentication in SecurityContext
        SecurityContext securityContext = SecurityContextHolder.createEmptyContext();
        securityContext.setAuthentication(authentication);
        SecurityContextHolder.setContext(securityContext);

        // Store SecurityContext in session
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, securityContext);

        // Store only the id and username: the User entity holds the password hash
        session.setAttribute(SessionUser.ATTRIBUTE, SessionUser.of(user));
    }
}
