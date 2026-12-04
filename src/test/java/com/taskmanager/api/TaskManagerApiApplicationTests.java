package com.taskmanager.api;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Full-context integration test against a throwaway PostgreSQL container
 * (the spec's "separate PostgreSQL test database"). Skipped when Docker is not running.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class TaskManagerApiApplicationTests {

	@Test
	void contextLoads() {
	}

}
