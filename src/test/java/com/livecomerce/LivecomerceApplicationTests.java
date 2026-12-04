package com.livecomerce;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Boots the whole application as production does. {@link AutoConfigureObservability} is required:
 * without it {@code @SpringBootTest} sets {@code management.tracing.enabled=false}, which turns off
 * Spring Modulith's {@code ModuleObservabilityAutoConfiguration} and with it the bean post-processor
 * that wraps module beans in proxies, so a bean that cannot be proxied would only fail in production.
 */
@SpringBootTest
@AutoConfigureObservability
class LivecomerceApplicationTests {

	@Test
	void contextLoads() {
	}

}
