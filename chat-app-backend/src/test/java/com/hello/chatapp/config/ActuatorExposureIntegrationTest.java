package com.hello.chatapp.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.amqp.RabbitAutoConfiguration;
import org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration;
import org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.boot.autoconfigure.session.SessionAutoConfiguration;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks that anonymous callers cannot reach Actuator on the public port.
 * Loads the production {@code application.yaml}, because the test one hides it on the classpath.
 * Spring Boot randomizes the management port only when that file separates it from the server port.
 */
@SpringBootTest(
        classes = ActuatorExposureIntegrationTest.TestApp.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.config.location=file:src/main/resources/application.yaml",
                "logging.file.path=target/logs"
        })
@AutoConfigureObservability(tracing = false)
class ActuatorExposureIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @LocalManagementPort
    private int managementPort;

    @Value("${management.server.address}")
    private String managementAddress;

    @ParameterizedTest
    @ValueSource(strings = {
            "/actuator", "/actuator/health", "/actuator/metrics", "/actuator/prometheus",
            "/actuator/threaddump", "/actuator/metrics-tags"
    })
    void publicPortDoesNotServeActuator(String path) {
        assertThat(restTemplate.getForEntity(path, String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void managementPortServesPrometheusOnLoopbackOnly() {
        assertThat(managementAddress).isEqualTo("127.0.0.1");
        assertThat(restTemplate
                .getForEntity("http://127.0.0.1:" + managementPort + "/actuator/prometheus", String.class)
                .getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Configuration
    @EnableAutoConfiguration(exclude = {
            DataSourceAutoConfiguration.class,
            HibernateJpaAutoConfiguration.class,
            RabbitAutoConfiguration.class,
            RedisAutoConfiguration.class,
            RedisRepositoriesAutoConfiguration.class,
            SessionAutoConfiguration.class
    })
    @Import({SecurityConfig.class, CorsConfig.class})
    static class TestApp {
    }
}
