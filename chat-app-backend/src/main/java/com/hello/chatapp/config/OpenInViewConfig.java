package com.hello.chatapp.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.orm.jpa.support.OpenEntityManagerInViewInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Replaces Spring Boot's open-in-view setup, which keeps one database connection from the first transaction to the end
 * of the request. Completing an upload scans files between two transactions, so it must not hold one (record 33).
 * Every other request keeps the default behavior.
 */
@Configuration(proxyBeanMethods = false)
public class OpenInViewConfig {

    private static final String COMPLETE_UPLOAD_PATH = "/api/media/messages/upload-sessions/*/complete";

    /**
     * Defining this bean turns Spring Boot's own interceptor off.
     */
    @Bean
    public OpenEntityManagerInViewInterceptor openEntityManagerInViewInterceptor() {
        return new OpenEntityManagerInViewInterceptor();
    }

    /**
     * Applies open-in-view to every request except the completion of an upload.
     */
    @Bean
    public WebMvcConfigurer openInViewConfigurer(OpenEntityManagerInViewInterceptor interceptor) {
        return new WebMvcConfigurer() {
            @Override
            public void addInterceptors(InterceptorRegistry registry) {
                registry.addWebRequestInterceptor(interceptor).excludePathPatterns(COMPLETE_UPLOAD_PATH);
            }
        };
    }
}
