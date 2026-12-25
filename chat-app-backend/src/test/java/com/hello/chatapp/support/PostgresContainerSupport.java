package com.hello.chatapp.support;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.test.context.DynamicPropertyRegistry;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Runs one disposable Postgres container per test JVM with Docker commands, and gives each test class its own
 * database in it, migrated by Flyway and validated against the entities.
 *
 * <p>Use it in a {@code @Tag("docker")} test class that is skipped without Docker:
 * {@code @EnabledIf("com.hello.chatapp.support.DockerAvailability#isAvailable")}.
 *
 * <p>Run with {@code -Dpostgres.keep=true} to keep the container and its databases after the run, to look at the
 * data the tests left. The log says how to connect. The next run, or {@code docker rm -f chat-app-postgres-test},
 * removes it.
 *
 * <p>The container has a fixed name, so only one test run at a time may use a Docker daemon: a second JVM's start
 * removes the first one's container. Surefire and Failsafe in one build run one after the other; don't run test
 * builds from two worktrees at once. The fixed name is what lets a run remove the container a kept or crashed run
 * left behind.
 */
public final class PostgresContainerSupport {

    /** Same image as the {@code postgres} service in {@code docker-compose.yml}; keep them in step. */
    private static final String IMAGE = "postgres:18-alpine";
    private static final String CONTAINER_NAME = "chat-app-postgres-test";
    private static final String USER = "postgres";
    private static final String PASSWORD = "postgres-test";
    private static final Duration STARTUP_TIMEOUT = Duration.ofSeconds(60);
    private static final boolean KEEP = Boolean.getBoolean("postgres.keep");
    private static final Logger logger = LoggerFactory.getLogger(PostgresContainerSupport.class);

    private static final Set<String> createdDatabases = new HashSet<>();
    private static int port;

    private PostgresContainerSupport() {
    }

    /**
     * Points the test context at a fresh database for {@code testClass}, with Flyway on and
     * {@code ddl-auto: validate}. Starts the container on first use.
     *
     * @param registry the test class's dynamic properties
     * @param testClass the test class; names its database
     */
    public static synchronized void register(DynamicPropertyRegistry registry, Class<?> testClass) {
        String database = databaseName(testClass);
        if (port == 0) {
            start();
        }
        if (createdDatabases.add(database)) {
            runCommand(List.of("docker", "exec", CONTAINER_NAME,
                    "psql", "-U", USER, "-c", "CREATE DATABASE " + database));
            if (KEEP) {
                logger.info("Kept after the run: docker exec -it {} psql -U {} -d {}", CONTAINER_NAME, USER, database);
            }
        }
        String url = "jdbc:postgresql://127.0.0.1:" + port + "/" + database;
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> USER);
        registry.add("spring.datasource.password", () -> PASSWORD);
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }

    /**
     * Starts the container, removing a leftover one first, and removes it when the JVM exits unless
     * {@code postgres.keep} is set.
     */
    private static void start() {
        removeContainer();
        runCommand(List.of(
                "docker", "run", "-d", "--rm",
                "--name", CONTAINER_NAME,
                "-p", "127.0.0.1::5432",
                "-e", "POSTGRES_USER=" + USER,
                "-e", "POSTGRES_PASSWORD=" + PASSWORD,
                IMAGE));
        if (!KEEP) {
            Runtime.getRuntime().addShutdownHook(new Thread(PostgresContainerSupport::removeContainer));
        }
        String mapped = runCommand(List.of("docker", "port", CONTAINER_NAME, "5432/tcp")).trim();
        port = Integer.parseInt(mapped.substring(mapped.lastIndexOf(':') + 1));
        if (KEEP) {
            logger.info("Keeping Postgres test container {} after the run: 127.0.0.1:{}, user {}, password {}",
                    CONTAINER_NAME, port, USER, PASSWORD);
        }
        awaitReady();
    }

    /**
     * Waits until Postgres accepts TCP connections. While the image initializes, its temporary server listens on
     * the Unix socket only, so checking TCP skips that phase.
     */
    private static void awaitReady() {
        Instant deadline = Instant.now().plus(STARTUP_TIMEOUT);
        while (Instant.now().isBefore(deadline)) {
            try {
                runCommand(List.of("docker", "exec", CONTAINER_NAME,
                        "pg_isready", "-h", "127.0.0.1", "-U", USER));
                return;
            } catch (IllegalStateException notReady) {
                sleep();
            }
        }
        throw new IllegalStateException("Timed out waiting for the Postgres test container");
    }

    /**
     * Removes the container if it exists.
     */
    private static void removeContainer() {
        try {
            runCommand(List.of("docker", "rm", "-f", CONTAINER_NAME));
        } catch (IllegalStateException ignored) {
            // Already absent.
        }
    }

    /**
     * Turns {@code FooIntegrationTest} into the database name {@code test_foointegrationtest}.
     *
     * @param testClass the test class
     * @return a lower-case database name
     */
    private static String databaseName(Class<?> testClass) {
        return "test_" + testClass.getSimpleName().toLowerCase(Locale.ROOT);
    }

    /**
     * Pauses between readiness checks.
     */
    private static void sleep() {
        try {
            Thread.sleep(500);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for Postgres", e);
        }
    }

    /**
     * Runs one command and returns its output.
     *
     * @param command the command and its arguments
     * @return standard output and error
     * @throws IllegalStateException when the command exits with a non-zero code
     */
    private static String runCommand(List<String> command) {
        try {
            Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            process.getInputStream().transferTo(output);
            int exitCode = process.waitFor();
            String text = output.toString(StandardCharsets.UTF_8);
            if (exitCode != 0) {
                throw new IllegalStateException("Command failed (" + String.join(" ", command) + "): " + text);
            }
            return text;
        } catch (IOException e) {
            throw new IllegalStateException("Could not run " + String.join(" ", command), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while running " + String.join(" ", command), e);
        }
    }
}
