package com.livecomerce.testsupport;

import io.awspring.cloud.sqs.config.SqsMessageListenerContainerFactory;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * Registers the SQS listener containers of a full application context without starting them:
 * starting one resolves its queue URL against real AWS, which would make the test depend on
 * credentials and network.
 */
@TestConfiguration(proxyBeanMethods = false)
public class SqsListenersNotStarted {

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
