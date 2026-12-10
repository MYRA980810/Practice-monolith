package com.livecomerce.testsupport;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Points Spring Data Redis at one Redis container shared by every Spring test context of the JVM,
 * so no test reaches the developer's local Redis. See {@link PostgresTestcontainer} for why the
 * container ignores {@code stop()}.
 */
@TestConfiguration(proxyBeanMethods = false)
public class RedisTestcontainer {

	private static final GenericContainer<?> REDIS = new SharedRedisContainer();

	/** A {@code GenericContainer} carries no image hint, so the connection name is given explicitly. */
	@Bean
	@ServiceConnection(name = "redis")
	GenericContainer<?> redisContainer() {
		return REDIS;
	}

	/** Same image as docker-compose.yml. */
	private static final class SharedRedisContainer extends GenericContainer<SharedRedisContainer> {

		SharedRedisContainer() {
			super(DockerImageName.parse("redis:7-alpine"));
			withExposedPorts(6379);
		}

		@Override
		public void stop() {
			// Shared by every cached context: Ryuk removes it when the JVM exits.
		}
	}
}
