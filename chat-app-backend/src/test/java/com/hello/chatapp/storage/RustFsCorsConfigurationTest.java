package com.hello.chatapp.storage;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies the local RustFS bucket CORS configuration.
 */
class RustFsCorsConfigurationTest {

    /**
     * Keeps both development and embedded frontend origins available.
     */
    @Test
    void allowedOrigins_includeLocalFrontendPorts() throws Exception {
        JsonNode config = new ObjectMapper().readTree(Path.of("docker/object-storage/rustfs-cors.json").toFile());
        List<String> origins = new ArrayList<>();
        config.at("/CORSRules/0/AllowedOrigins").forEach(origin -> origins.add(origin.asText()));

        assertThat(origins).contains(
                "http://localhost:3000",
                "http://127.0.0.1:3000",
                "http://localhost:9010",
                "http://127.0.0.1:9010");
    }
}
