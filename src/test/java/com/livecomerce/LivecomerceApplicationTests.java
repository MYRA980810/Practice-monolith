package com.livecomerce;

import com.livecomerce.testsupport.PostgresTestcontainer;
import com.livecomerce.testsupport.RedisTestcontainer;
import com.livecomerce.testsupport.SqsListenersNotStarted;
import io.awspring.cloud.sqs.listener.MessageListenerContainer;
import io.awspring.cloud.sqs.listener.MessageListenerContainerRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Boots the whole application as production does. {@link AutoConfigureObservability} is required:
 * without it {@code @SpringBootTest} sets {@code management.tracing.enabled=false}, which turns off
 * Spring Modulith's {@code ModuleObservabilityAutoConfiguration} and with it the bean post-processor
 * that wraps module beans in proxies, so a bean that cannot be proxied would only fail in production.
 *
 * <p>SQS listener containers are registered but not started ({@link SqsListenersNotStarted}).
 *
 * <p>PostgreSQL and Redis are the shared Testcontainers instances, never the local dev services.
 */
@SpringBootTest
@AutoConfigureObservability
@ActiveProfiles("test")
@Import({PostgresTestcontainer.class, RedisTestcontainer.class, SqsListenersNotStarted.class})
class LivecomerceApplicationTests {

	@Autowired
	private MessageListenerContainerRegistry sqsListenerContainers;

	@Test
	void contextLoads() {
		assertThat(sqsListenerContainers.getListenerContainers())
				.isNotEmpty()
				.noneMatch(MessageListenerContainer::isRunning);
	}

}
