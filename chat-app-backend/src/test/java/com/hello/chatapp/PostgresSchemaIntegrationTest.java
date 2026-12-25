package com.hello.chatapp;

import com.hello.chatapp.support.PostgresContainerSupport;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Applies every Flyway migration to a real Postgres and starts JPA with {@code ddl-auto: validate}, so the context
 * only loads when the migrated schema matches the entities. Skipped without Docker.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Tag("docker")
@EnabledIf("com.hello.chatapp.support.DockerAvailability#isAvailable")
class PostgresSchemaIntegrationTest {

    @Autowired
    private Flyway flyway;

    /**
     * Gives this class its own Postgres database.
     */
    @DynamicPropertySource
    static void registerPostgres(DynamicPropertyRegistry registry) {
        PostgresContainerSupport.register(registry, PostgresSchemaIntegrationTest.class);
    }

    /**
     * The context loaded, so Hibernate validated the schema; Flyway left nothing pending.
     */
    @Test
    void migrations_applyOnPostgresAndMatchTheEntities() {
        assertThat(flyway.info().current()).isNotNull();
        assertThat(flyway.info().pending()).isEmpty();
    }
}
