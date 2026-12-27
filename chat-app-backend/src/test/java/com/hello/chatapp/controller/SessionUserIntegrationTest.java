package com.hello.chatapp.controller;

import com.hello.chatapp.config.CorsConfig;
import com.hello.chatapp.config.SecurityConfig;
import com.hello.chatapp.entity.User;
import com.hello.chatapp.exception.GlobalExceptionHandler;
import com.hello.chatapp.model.SessionUser;
import com.hello.chatapp.repository.UserRepository;
import com.hello.chatapp.service.AuthService;
import com.hello.chatapp.service.CurrentUserService;
import com.hello.chatapp.service.GroupService;
import com.hello.chatapp.support.IsolatedH2DataSourceSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.amqp.RabbitAutoConfiguration;
import org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration;
import org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.autoconfigure.session.SessionAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.serializer.support.SerializationDelegate;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Logs in over HTTP, through the real security filters and with a real database, to check what the session keeps about
 * the user and that requests use the current account (AUTH-030, record 58).
 */
@SpringBootTest(classes = SessionUserIntegrationTest.TestApp.class)
@AutoConfigureMockMvc
@DirtiesContext
class SessionUserIntegrationTest {

    private static final String PASSWORD = "correct-password";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @MockitoBean
    private GroupService groupService;

    private User user;
    private MockHttpSession session;

    /**
     * Gives the context its own database.
     */
    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        IsolatedH2DataSourceSupport.register(registry, SessionUserIntegrationTest.class);
    }

    /**
     * Step 1 of AUTH-030, shared by every test: user A logs in.
     */
    @BeforeEach
    void logIn() throws Exception {
        String username = "user_" + UUID.randomUUID().toString().replace("-", "");
        user = userRepository.save(new User(username, passwordEncoder.encode(PASSWORD), "Old Name"));
        session = new MockHttpSession();
        MockHttpServletResponse response = mockMvc.perform(post("/api/auth/login")
                .session(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\": \"%s\", \"password\": \"%s\"}".formatted(username, PASSWORD)))
                .andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(200);
    }

    /**
     * AUTH-030 step 1: the session, written the way Spring Session writes it to Redis, holds no password hash.
     */
    @Test
    void auth030_login_storesNoPasswordHashInTheSession() throws Exception {
        // Expected: the session keeps A's id and username, and no attribute contains the hash.
        assertThat(session.getAttribute(SessionUser.ATTRIBUTE))
                .isEqualTo(new SessionUser(user.getId(), user.getUsername()));
        List<String> attributeNames = Collections.list(session.getAttributeNames());
        assertThat(attributeNames).hasSizeGreaterThan(1);
        for (String name : attributeNames) {
            ByteArrayOutputStream stored = new ByteArrayOutputStream();
            new SerializationDelegate(getClass().getClassLoader()).serialize(session.getAttribute(name), stored);
            assertThat(stored.toString(StandardCharsets.ISO_8859_1)).doesNotContain(user.getPassword());
        }
    }

    /**
     * AUTH-030 step 2: a change to the account shows without a new login.
     */
    @Test
    void auth030_fullnameChanges_isUsedByTheOpenSession() throws Exception {
        user.setFullname("New Name");
        userRepository.save(user);

        // Step 2. Call the auth check. Expected: it answers with the new name.
        MockHttpServletResponse response =
                mockMvc.perform(get("/api/auth/check").session(session)).andReturn().getResponse();
        assertThat(response.getContentAsString())
                .contains("\"authenticated\":true", user.getUsername(), "\"fullname\":\"New Name\"");
    }

    /**
     * AUTH-030 step 3: a session does not outlive its account.
     */
    @Test
    void auth030_accountIsDeleted_sessionIsRefused() throws Exception {
        assertThat(getGroupsStatus()).isEqualTo(200);
        userRepository.delete(user);

        // Step 3. Call a protected endpoint. Expected: 401.
        assertThat(getGroupsStatus()).isEqualTo(401);
    }

    /**
     * AUTH-030 step 4: the auth check agrees with the protected endpoints, or the frontend would loop between login and
     * chat.
     */
    @Test
    void auth030_accountIsDeleted_authCheckReportsSignedOut() throws Exception {
        userRepository.delete(user);

        // Step 4. Call the auth check. Expected: it answers that nobody is logged in.
        MockHttpServletResponse response =
                mockMvc.perform(get("/api/auth/check").session(session)).andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString())
                .contains("\"authenticated\":false")
                .doesNotContain(user.getUsername());
    }

    private int getGroupsStatus() throws Exception {
        return mockMvc.perform(get("/api/groups").session(session)).andReturn().getResponse().getStatus();
    }

    /**
     * Login and one protected endpoint with their database, without RabbitMQ and Redis.
     */
    @Configuration
    @EnableAutoConfiguration(exclude = {
            RabbitAutoConfiguration.class,
            RedisAutoConfiguration.class,
            RedisRepositoriesAutoConfiguration.class,
            SessionAutoConfiguration.class
    })
    @EntityScan("com.hello.chatapp.entity")
    @EnableJpaRepositories("com.hello.chatapp.repository")
    @Import({
            AuthController.class,
            GroupController.class,
            AuthService.class,
            CurrentUserService.class,
            SecurityConfig.class,
            CorsConfig.class,
            GlobalExceptionHandler.class
    })
    static class TestApp {
    }
}
