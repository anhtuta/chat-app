package com.hello.chatapp.support;

import com.sun.net.httpserver.HttpServer;
import org.springframework.test.context.DynamicPropertyRegistry;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;

/**
 * Lets Spring tests start the S3 storage provider without a storage server. The stub only answers the bucket check
 * made at startup; tests that move objects need a real server, as in the {@code storage} package.
 */
public final class S3StubSupport {

    private S3StubSupport() {
    }

    /**
     * Points the S3 provider at a stub that reports every bucket as existing.
     */
    public static void register(DynamicPropertyRegistry registry) {
        String endpoint = start();
        registry.add("chat.media.s3.endpoint", () -> endpoint);
    }

    /**
     * Starts a stub on a free loopback port. Its dispatcher is a daemon thread, so it ends with the test JVM.
     */
    private static String start() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/", exchange -> {
                exchange.sendResponseHeaders("HEAD".equals(exchange.getRequestMethod()) ? 200 : 501, -1);
                exchange.close();
            });
            Thread starter = new Thread(server::start);
            starter.setDaemon(true);
            starter.start();
            starter.join();
            return "http://localhost:" + server.getAddress().getPort();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
