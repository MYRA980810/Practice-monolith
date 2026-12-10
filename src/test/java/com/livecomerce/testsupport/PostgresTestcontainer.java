package com.livecomerce.testsupport;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Points the datasource (and Flyway) at one PostgreSQL container shared by every Spring test
 * context of the JVM, so no test reaches the developer's local database.
 *
 * <p>Spring Boot starts a container bean once per application context and closes it when that
 * context closes. The bean method therefore returns a JVM-wide instance whose {@code stop()} is a
 * no-op: the first context starts it, later contexts reuse it, and a context evicted from the test
 * context cache cannot stop it under the others. Testcontainers' Ryuk sidecar removes it when the
 * JVM exits.
 */
@TestConfiguration(proxyBeanMethods = false)
public class PostgresTestcontainer {

	private static final PostgreSQLContainer<?> POSTGRES = new SharedPostgreSQLContainer();

	@Bean
	@ServiceConnection
	PostgreSQLContainer<?> postgresContainer() {
		return POSTGRES;
	}

	/** Same image as docker-compose.yml, so migrations run against the same engine version. */
	private static final class SharedPostgreSQLContainer extends PostgreSQLContainer<SharedPostgreSQLContainer> {

		SharedPostgreSQLContainer() {
			super(DockerImageName.parse("postgres:16-alpine"));
		}

		@Override
		public void stop() {
			// Shared by every cached context: Ryuk removes it when the JVM exits.
		}
	}
}
