package com.hello.chatapp.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.session.web.http.CookieHttpSessionIdResolver;
import org.springframework.session.web.http.CookieSerializer;
import org.springframework.session.web.http.HeaderHttpSessionIdResolver;
import org.springframework.session.web.http.HttpSessionIdResolver;

import java.util.List;

/**
 * Lets a client choose how it carries its session id. A request with {@code X-Auth-Mode: token} (native apps) uses only
 * the {@code X-Auth-Token} header; any other request (browsers) uses only the session cookie. The modes never mix, so
 * the web session id is never readable by JavaScript.
 */
public class AuthModeSessionIdResolver implements HttpSessionIdResolver {

    public static final String AUTH_MODE_HEADER = "X-Auth-Mode";
    public static final String TOKEN_MODE = "token";

    private final HttpSessionIdResolver tokenResolver = HeaderHttpSessionIdResolver.xAuthToken();
    private final HttpSessionIdResolver cookieResolver;

    public AuthModeSessionIdResolver(CookieSerializer cookieSerializer) {
        CookieHttpSessionIdResolver resolver = new CookieHttpSessionIdResolver();
        resolver.setCookieSerializer(cookieSerializer);
        this.cookieResolver = resolver;
    }

    @Override
    public List<String> resolveSessionIds(HttpServletRequest request) {
        return resolverFor(request).resolveSessionIds(request);
    }

    @Override
    public void setSessionId(HttpServletRequest request, HttpServletResponse response, String sessionId) {
        resolverFor(request).setSessionId(request, response, sessionId);
    }

    @Override
    public void expireSession(HttpServletRequest request, HttpServletResponse response) {
        resolverFor(request).expireSession(request, response);
    }

    /**
     * Picks the header or the cookie from the mode the client asked for.
     */
    private HttpSessionIdResolver resolverFor(HttpServletRequest request) {
        return TOKEN_MODE.equals(request.getHeader(AUTH_MODE_HEADER)) ? tokenResolver : cookieResolver;
    }
}
