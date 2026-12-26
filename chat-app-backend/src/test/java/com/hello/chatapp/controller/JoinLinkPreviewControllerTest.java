package com.hello.chatapp.controller;

import com.hello.chatapp.config.CorsConfig;
import com.hello.chatapp.config.SecurityConfig;
import com.hello.chatapp.constant.JoinLinkStatus;
import com.hello.chatapp.dto.JoinLinkPreviewResponse;
import com.hello.chatapp.exception.TooManyRequestsException;
import com.hello.chatapp.service.CurrentUserService;
import com.hello.chatapp.service.GroupMembershipService;
import com.hello.chatapp.service.RateLimitService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Who may call the join-link preview, through the real security filter chain.
 */
@WebMvcTest(controllers = GroupMembershipController.class)
@Import({ SecurityConfig.class, CorsConfig.class })
class JoinLinkPreviewControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private GroupMembershipService groupMembershipService;

    @MockitoBean
    private RateLimitService rateLimitService;

    @MockitoBean
    private CurrentUserService currentUserService;

    /** A signed-out user gets the preview. */
    @Test
    void preview_withoutLogin_isAllowed() throws Exception {
        when(groupMembershipService.previewJoinLink("abc")).thenReturn(
                JoinLinkPreviewResponse.builder().status(JoinLinkStatus.ACTIVE).groupName("Backend Guild").build());

        MockHttpServletResponse response = get("/api/groups/join-links/abc/preview");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).contains("\"status\":\"ACTIVE\"", "\"groupName\":\"Backend Guild\"");
    }

    /** Opening the preview to everyone did not open the endpoints next to it. */
    @Test
    void otherJoinLinkEndpoints_withoutLogin_areRefused() throws Exception {
        assertThat(get("/api/groups/1/join-links").getStatus()).isEqualTo(401);
        assertThat(mockMvc.perform(MockMvcRequestBuilders.post("/api/groups/join-links/abc/join"))
                .andReturn().getResponse().getStatus()).isEqualTo(401);
    }

    /** Over the limit, the caller gets 429 and the link is not looked up. */
    @Test
    void preview_overRateLimit_isRefusedBeforeLookup() throws Exception {
        doThrow(new TooManyRequestsException("Too many requests"))
                .when(rateLimitService).check(eq("join-link-preview"), eq("127.0.0.1"), anyInt(), any());

        assertThat(get("/api/groups/join-links/abc/preview").getStatus()).isEqualTo(429);
        verifyNoInteractions(groupMembershipService);
    }

    /** Sends a GET request without a session. */
    private MockHttpServletResponse get(String path) throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.get(path)).andReturn().getResponse();
    }
}
