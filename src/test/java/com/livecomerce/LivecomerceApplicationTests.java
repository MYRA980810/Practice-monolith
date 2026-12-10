package com.livecomerce;

import com.livecomerce.testsupport.PostgresTestcontainer;
import com.livecomerce.testsupport.RedisTestcontainer;
import io.awspring.cloud.sqs.config.SqsMessageListenerContainerFactory;
import io.awspring.cloud.sqs.listener.MessageListenerContainer;
import io.awspring.cloud.sqs.listener.MessageListenerContainerRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Boots the whole application as production does. {@link AutoConfigureObservability} is required:
 * without it {@code @SpringBootTest} sets {@code management.tracing.enabled=false}, which turns off
 * Spring Modulith's {@code ModuleObservabilityAutoConfiguration} and with it the bean post-processor
 * that wraps module beans in proxies, so a bean that cannot be proxied would only fail in production.
 *
 * <p>SQS listener containers are registered but not started: starting one resolves its queue URL
 * against real AWS, which would make the test depend on credentials and network.
 *
 * <p>PostgreSQL and Redis are the shared Testcontainers instances, never the local dev services.
 */
@SpringBootTest
@AutoConfigureObservability
@ActiveProfiles("test")
@Import({PostgresTestcontainer.class, RedisTestcontainer.class})
class LivecomerceApplicationTests {

	@Autowired
	private MessageListenerContainerRegistry sqsListenerContainers;

	@Test
	void contextLoads() {
		assertThat(sqsListenerContainers.getListenerContainers())
				.isNotEmpty()
				.noneMatch(MessageListenerContainer::isRunning);
	}

	@TestConfiguration
	static class SqsListenersNotStarted {

		/** Spring Cloud AWS 3.4 has no auto-startup property, so the auto-configured factory is tuned here. */
		@Bean
		static BeanPostProcessor sqsListenersAutoStartupOff() {
			return new BeanPostProcessor() {
				@Override
				public Object postProcessAfterInitialization(Object bean, String beanName) {
					if (bean instanceof SqsMessageListenerContainerFactory<?> factory) {
						factory.configure(options -> options.autoStartup(false));
					}
					return bean;
				}
			};
		}
	}

}
