package com.hello.chatapp;

import com.hello.chatapp.listener.DynamicRabbitMQListener;
import com.hello.chatapp.support.IsolatedH2DataSourceSupport;
import com.hello.chatapp.support.S3StubSupport;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Smoke test for the full application context. The beans that contact RabbitMQ at startup are mocked, so the test
 * needs no broker and does not touch the queues of one that happens to be running.
 */
@SpringBootTest
class ChatAppApplicationTests {

	@MockitoBean
	private AmqpAdmin amqpAdmin;

	@MockitoBean
	private DynamicRabbitMQListener dynamicRabbitMQListener;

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
