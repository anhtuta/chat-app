package com.hello.chatapp;

import com.hello.chatapp.support.IsolatedH2DataSourceSupport;
import com.hello.chatapp.support.S3StubSupport;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Smoke test for the full application context.
 */
@SpringBootTest
class ChatAppApplicationTests {

	/**
	 * Gives the context its own database and a storage stub.
	 */
	@DynamicPropertySource
	static void registerTestInfrastructure(DynamicPropertyRegistry registry) {
		IsolatedH2DataSourceSupport.register(registry, ChatAppApplicationTests.class);
		S3StubSupport.register(registry);
	}

	@Test
	void contextLoads() {
	}

}
