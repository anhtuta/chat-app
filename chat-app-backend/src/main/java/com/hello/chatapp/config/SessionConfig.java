package com.hello.chatapp.config;

import org.springframework.boot.autoconfigure.web.ServerProperties;
import org.springframework.boot.context.properties.PropertyMapper;
import org.springframework.boot.web.server.Cookie;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.session.web.http.DefaultCookieSerializer;
import org.springframework.session.web.http.HttpSessionIdResolver;

import java.time.Duration;

/**
 * Configures how clients carry their Spring Session id.
 */
@Configuration
public class SessionConfig {

    /**
     * Accepts the session cookie or, for native apps, a header token.
     */
    @Bean
    public HttpSessionIdResolver httpSessionIdResolver(ServerProperties serverProperties) {
        return new AuthModeSessionIdResolver(
                cookieSerializer(serverProperties.getServlet().getSession().getCookie()));
    }

    /**
     * Applies {@code server.servlet.session.cookie.*} the way Spring Boot does. Spring Boot stops creating this
     * serializer itself once the application has its own {@link HttpSessionIdResolver}.
     */
    private DefaultCookieSerializer cookieSerializer(Cookie cookie) {
        DefaultCookieSerializer serializer = new DefaultCookieSerializer();
        PropertyMapper map = PropertyMapper.get().alwaysApplyingWhenNonNull();
        map.from(cookie::getName).to(serializer::setCookieName);
        map.from(cookie::getDomain).to(serializer::setDomainName);
        map.from(cookie::getPath).to(serializer::setCookiePath);
        map.from(cookie::getHttpOnly).to(serializer::setUseHttpOnlyCookie);
        map.from(cookie::getSecure).to(serializer::setUseSecureCookie);
        map.from(cookie::getMaxAge).asInt(Duration::getSeconds).to(serializer::setCookieMaxAge);
        map.from(cookie::getSameSite).as(Cookie.SameSite::attributeValue).to(serializer::setSameSite);
        map.from(cookie::getPartitioned).to(serializer::setPartitioned);
        return serializer;
    }
}
