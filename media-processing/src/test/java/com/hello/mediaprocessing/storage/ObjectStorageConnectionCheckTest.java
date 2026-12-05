package com.hello.mediaprocessing.storage;

import com.sun.net.httpserver.HttpServer;
import io.micronaut.context.ApplicationContext;
import io.micronaut.context.exceptions.BeanInstantiationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Exercises the eager worker startup check against an endpoint that only allows one object read.
 */
class ObjectStorageConnectionCheckTest {

    private static final String PROBE_REQUEST = "HEAD /worker-media/health/ready";

    private final List<String> requests = new CopyOnWriteArrayList<>();
    private HttpServer server;

    /** Starts a storage stub that denies bucket listing and all other object requests. */
    @BeforeEach
    void startStorage() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            try (exchange) {
                String request = exchange.getRequestMethod() + " " + exchange.getRequestURI();
                requests.add(request);
                if (PROBE_REQUEST.equals(request)) {
                    exchange.getResponseHeaders().set("Last-Modified", "Tue, 24 Nov 2026 10:00:00 GMT");
                    exchange.getResponseHeaders().set("ETag", "\"probe\"");
                    exchange.getResponseHeaders().set("Content-Length", "0");
                    exchange.sendResponseHeaders(200, -1);
                } else {
                    exchange.sendResponseHeaders(403, -1);
                }
            }
        });
        server.start();
    }

    /** Closes the stub after each startup attempt. */
    @AfterEach
    void stopStorage() {
        server.stop(0);
    }

    /** An enabled worker checks the configured object during context startup. */
    @Test
    void enabledWorkerChecksObjectWithoutListingBuckets() {
        try (ApplicationContext context = workerContext(true, "health/ready")) {
            context.start();

            assertThat(requests).containsExactly(PROBE_REQUEST);
        }
    }

    /** Inaccessible probe objects fail startup before any job can be processed. */
    @Test
    void enabledWorkerFailsStartupWhenObjectIsInaccessible() {
        try (ApplicationContext context = workerContext(true, "health/denied")) {
            assertThatThrownBy(context::start)
                    .isInstanceOf(BeanInstantiationException.class)
                    .hasStackTraceContaining("Cannot read startup probe worker-media/health/denied");
            assertThat(requests).containsExactly("HEAD /worker-media/health/denied");
        }
    }

    /** Disabled workers do not check storage. */
    @Test
    void disabledWorkerDoesNotCheckStorage() {
        try (ApplicationContext context = workerContext(false, "health/denied")) {
            context.start();

            assertThat(requests).isEmpty();
        }
    }

    /** Builds a worker context with the test endpoint and no RabbitMQ consumer. */
    private ApplicationContext workerContext(boolean enabled, String objectKey) {
        return ApplicationContext.builder()
                .properties(Map.of(
                        "media-processing.worker.enabled", enabled,
                        "media-processing.worker.handoff", "JOB_TABLE",
                        "media-processing.storage.minio.endpoint", "http://127.0.0.1:" + server.getAddress().getPort(),
                        "media-processing.storage.startup-check-bucket", "worker-media",
                        "media-processing.storage.startup-check-object-key", objectKey))
                .build();
    }
}
