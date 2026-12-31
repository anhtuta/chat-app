package com.hello.chatapp.controller;

import com.hello.chatapp.config.CorsConfig;
import com.hello.chatapp.config.SecurityConfig;
import com.hello.chatapp.config.SessionConfig;
import com.hello.chatapp.entity.User;
import com.hello.chatapp.exception.GlobalExceptionHandler;
import com.hello.chatapp.repository.UserRepository;
import com.hello.chatapp.service.AuthService;
import com.hello.chatapp.service.CurrentUserService;
import com.hello.chatapp.service.GroupService;
import com.hello.chatapp.support.IsolatedH2DataSourceSupport;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.amqp.RabbitAutoConfiguration;
import org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration;
import org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.session.MapSessionRepository;
import org.springframework.session.config.annotation.web.http.EnableSpringHttpSession;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Checks how a client carries its session, through the real Spring Session and security filters. Sessions are kept in
 * memory instead of Redis.
 */
@SpringBootTest(
        classes = AuthSessionIntegrationTest.TestApp.class,
        properties = "server.servlet.session.cookie.name=" + AuthSessionIntegrationTest.COOKIE)
@AutoConfigureMockMvc
@DirtiesContext
class AuthSessionIntegrationTest {

    static final String COOKIE = "CHATAPP_SESSION";

    private static final String MODE = "X-Auth-Mode";
    private static final String TOKEN = "X-Auth-Token";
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

    /**
     * Gives the context its own database.
     */
    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        IsolatedH2DataSourceSupport.register(registry, AuthSessionIntegrationTest.class);
    }

    /**
     * Precondition of every row: user A exists.
     */
    @BeforeEach
    void createUser() {
        String username = "user_" + UUID.randomUUID().toString().replace("-", "");
        user = userRepository.save(new User(username, passwordEncoder.encode(PASSWORD), "User A"));
    }

    /**
     * AUTH-016: the session cookie from login authorizes later requests.
     */
    @Test
    void auth016_loginCookie_authorizesLaterRequests() throws Exception {
        // Step 1. Log in as A. Expected: login sets the session cookie.
        Cookie cookie = perform(login()).getCookie(COOKIE);
        assertThat(cookie).isNotNull();
        assertThat(cookie.isHttpOnly()).isTrue();

        // Step 2. Call a protected endpoint with the cookie. Expected: it is answered as A.
        assertThat(perform(get("/api/groups").cookie(cookie)).getStatus()).isEqualTo(200);
        assertThat(perform(get("/api/auth/check").cookie(cookie)).getContentAsString())
                .contains("\"authenticated\":true", user.getUsername());
    }

    /**
     * AUTH-022: logging out ends the session.
     */
    @Test
    void auth022_logout_endsTheCookieSession() throws Exception {
        Cookie cookie = perform(login()).getCookie(COOKIE);
        assertThat(perform(get("/api/groups").cookie(cookie)).getStatus()).isEqualTo(200);

        // Step 1. Log out. Expected: logout succeeds.
        assertThat(perform(post("/api/auth/logout").cookie(cookie)).getStatus()).isEqualTo(200);

        // Step 2. Call a protected endpoint with the old cookie. Expected: 401.
        assertThat(perform(get("/api/groups").cookie(cookie)).getStatus()).isEqualTo(401);
    }

    /**
     * AUTH-031 step 1: token login returns the session in a header.
     */
    @Test
    void auth031_tokenLogin_returnsHeaderAndNoCookie() throws Exception {
        // Step 1. Log in as A in token mode. Expected: an X-Auth-Token header and no cookie.
        MockHttpServletResponse response = perform(tokenMode(login()));
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader(TOKEN)).isNotBlank();
        assertThat(response.getHeader(HttpHeaders.SET_COOKIE)).isNull();
    }

    /**
     * AUTH-031 steps 2 and 3: the token authorizes later requests.
     */
    @Test
    void auth031_token_authorizesLaterRequests() throws Exception {
        String token = perform(tokenMode(login())).getHeader(TOKEN);

        // Step 2. Call a protected endpoint with the token. Expected: it is answered.
        assertThat(getGroupsWithToken(token)).isEqualTo(200);

        // Step 3. Call the auth check with the token. Expected: authenticated as A.
        assertThat(perform(withToken(get("/api/auth/check"), token)).getContentAsString())
                .contains("\"authenticated\":true", user.getUsername());
    }

    /**
     * AUTH-032 step 1: web login never shows the session id in a header.
     */
    @Test
    void auth032_loginWithoutMode_setsOnlyTheCookie() throws Exception {
        // Step 1. Log in as A without X-Auth-Mode. Expected: the HttpOnly cookie and no X-Auth-Token.
        assertOnlyCookie(perform(login()));
    }

    /**
     * AUTH-032 step 2: an unknown mode is cookie mode.
     */
    @Test
    void auth032_loginWithUnknownMode_setsOnlyTheCookie() throws Exception {
        // Step 2. Log in as A with an unknown X-Auth-Mode. Expected: the HttpOnly cookie and no X-Auth-Token.
        assertOnlyCookie(perform(login().header(MODE, "other")));
    }

    /**
     * AUTH-033 step 1: a token is ignored in cookie mode.
     */
    @Test
    void auth033_tokenWithoutMode_isRefused() throws Exception {
        String token = perform(tokenMode(login())).getHeader(TOKEN);

        // Step 1. Call a protected endpoint with the token but without X-Auth-Mode. Expected: 401.
        assertThat(perform(get("/api/groups").header(TOKEN, token)).getStatus()).isEqualTo(401);
    }

    /**
     * AUTH-033 step 2: a cookie is ignored in token mode.
     */
    @Test
    void auth033_cookieInTokenMode_isRefused() throws Exception {
        Cookie cookie = perform(login()).getCookie(COOKIE);

        // Step 2. Call a protected endpoint in token mode with only the cookie. Expected: 401.
        assertThat(perform(tokenMode(get("/api/groups")).cookie(cookie)).getStatus()).isEqualTo(401);
    }

    /**
     * AUTH-034 steps 1 and 2: login with an existing cookie session changes its id.
     */
    @Test
    void auth034_loginWithExistingCookieSession_changesItsId() throws Exception {
        // Precondition: an anonymous session exists. The auth check creates one.
        Cookie oldCookie = perform(get("/api/auth/check")).getCookie(COOKIE);
        assertThat(oldCookie).isNotNull();

        // Step 1. Log in as A with that cookie. Expected: a different session id.
        Cookie newCookie = perform(login().cookie(oldCookie)).getCookie(COOKIE);
        assertThat(newCookie).isNotNull();
        assertThat(newCookie.getValue()).isNotEqualTo(oldCookie.getValue());

        // Step 2. Call a protected endpoint with both ids. Expected: the old one gets 401, the new one works.
        assertThat(perform(get("/api/groups").cookie(oldCookie)).getStatus()).isEqualTo(401);
        assertThat(perform(get("/api/groups").cookie(newCookie)).getStatus()).isEqualTo(200);
    }

    /**
     * AUTH-034 step 3: the same with a token session.
     */
    @Test
    void auth034_loginWithExistingTokenSession_changesItsId() throws Exception {
        // Precondition: an anonymous session exists. The auth check creates one.
        String oldToken = perform(tokenMode(get("/api/auth/check"))).getHeader(TOKEN);
        assertThat(oldToken).isNotBlank();

        // Step 3. Repeat steps 1 and 2 with a token. Expected: a new id; the old one gets 401, the new one works.
        String newToken = perform(withToken(login(), oldToken)).getHeader(TOKEN);
        assertThat(newToken).isNotBlank().isNotEqualTo(oldToken);
        assertThat(getGroupsWithToken(oldToken)).isEqualTo(401);
        assertThat(getGroupsWithToken(newToken)).isEqualTo(200);
    }

    /**
     * AUTH-035: logging out ends the token session.
     */
    @Test
    void auth035_logout_endsTheTokenSession() throws Exception {
        String token = perform(tokenMode(login())).getHeader(TOKEN);
        assertThat(getGroupsWithToken(token)).isEqualTo(200);

        // Step 1. Log out with the token. Expected: success and an empty X-Auth-Token.
        MockHttpServletResponse response = perform(withToken(post("/api/auth/logout"), token));
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader(TOKEN)).isEmpty();

        // Step 2. Call a protected endpoint with the old token. Expected: 401.
        assertThat(getGroupsWithToken(token)).isEqualTo(401);
    }

    /**
     * AUTH-036 step 1: a protected endpoint refuses an unknown token.
     */
    @Test
    void auth036_unknownToken_isRefused() throws Exception {
        // Step 1. Call a protected endpoint with a token that has no session. Expected: a 401 JSON error.
        MockHttpServletResponse response =
                perform(withToken(get("/api/groups"), UUID.randomUUID().toString()));
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentAsString()).contains("\"status\":401", "\"path\":\"/api/groups\"");
    }

    /**
     * AUTH-036 step 2: the auth check reports an unknown token as signed out.
     */
    @Test
    void auth036_unknownToken_authCheckReportsSignedOut() throws Exception {
        // Step 2. Call the auth check with a token that has no session. Expected: not authenticated.
        MockHttpServletResponse response =
                perform(withToken(get("/api/auth/check"), UUID.randomUUID().toString()));
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).contains("\"authenticated\":false");
    }

    /**
     * Checks that a login response carries the session in the HttpOnly cookie and not in a header.
     */
    private void assertOnlyCookie(MockHttpServletResponse response) {
        Cookie cookie = response.getCookie(COOKIE);
        assertThat(cookie).isNotNull();
        assertThat(cookie.isHttpOnly()).isTrue();
        assertThat(response.getHeader(TOKEN)).isNull();
    }

    private int getGroupsWithToken(String token) throws Exception {
        return perform(withToken(get("/api/groups"), token)).getStatus();
    }

    private MockHttpServletRequestBuilder tokenMode(MockHttpServletRequestBuilder request) {
        return request.header(MODE, "token");
    }

    private MockHttpServletRequestBuilder withToken(MockHttpServletRequestBuilder request, String token) {
        return tokenMode(request).header(TOKEN, token);
    }

    /**
     * A login request of user A, in cookie mode unless a test adds the mode header.
     */
    private MockHttpServletRequestBuilder login() {
        return post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\": \"%s\", \"password\": \"%s\"}".formatted(user.getUsername(), PASSWORD));
    }

    private MockHttpServletResponse perform(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request).andReturn().getResponse();
    }

    /**
     * Auth endpoints and one protected endpoint with their database and an in-memory session store, without RabbitMQ
     * and Redis.
     */
    @Configuration
    @EnableSpringHttpSession
    @EnableAutoConfiguration(exclude = {
            RabbitAutoConfiguration.class,
            RedisAutoConfiguration.class,
            RedisRepositoriesAutoConfiguration.class
    })
    @EntityScan("com.hello.chatapp.entity")
    @EnableJpaRepositories("com.hello.chatapp.repository")
    @Import({
            AuthController.class,
            GroupController.class,
            AuthService.class,
            CurrentUserService.class,
            SecurityConfig.class,
            SessionConfig.class,
            CorsConfig.class,
            GlobalExceptionHandler.class
    })
    static class TestApp {

        /**
         * Replaces the Redis session store.
         */
        @Bean
        MapSessionRepository sessionRepository() {
            return new MapSessionRepository(new ConcurrentHashMap<>());
        }
    }
}
