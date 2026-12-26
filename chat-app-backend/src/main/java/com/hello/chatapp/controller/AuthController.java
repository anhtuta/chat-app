package com.hello.chatapp.controller;

import com.hello.chatapp.dto.AuthCheckResponse;
import com.hello.chatapp.dto.AuthResponse;
import com.hello.chatapp.dto.UserRequest;
import com.hello.chatapp.entity.User;
import com.hello.chatapp.exception.BadRequestException;
import com.hello.chatapp.model.SessionUser;
import com.hello.chatapp.service.AuthService;
import com.hello.chatapp.service.CurrentUserService;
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

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody UserRequest request, HttpSession session) {
        // Validate input
        validateUserRequest(request);

        User user = authService.login(request.getUsername(), request.getPassword());

        // Authenticate user with Spring Security
        authenticateUser(user, session);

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
     * Returns whether the current request has an authenticated session user.
     * When authenticated, includes username from the security context and the current fullname from the database.
     */
    @GetMapping("/check")
    public ResponseEntity<AuthCheckResponse> checkAuth(HttpSession session) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        if (authentication != null && authentication.isAuthenticated()
                && !authentication.getName().equals("anonymousUser")) {
            return ResponseEntity.ok(AuthCheckResponse.builder()
                    .authenticated(true)
                    .username(authentication.getName())
                    .fullname(currentUserService.findUser(session).map(User::getFullname).orElse(null))
                    .build());
        } else {
            return ResponseEntity.ok(AuthCheckResponse.builder()
                    .authenticated(false)
                    .build());
        }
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

    private void authenticateUser(User user, HttpSession session) {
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
