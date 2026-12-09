package com.taskmanager.api.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class TestDatabaseGuardTest {

	private static final String[] LOCAL = { "local" };

	@Test
	void localDatabasesAreAllowed() {
		assertThatCode(() -> TestDatabaseGuard.check(LOCAL, "jdbc:postgresql://localhost:5433/taskmanager"))
				.doesNotThrowAnyException();
		assertThatCode(() -> TestDatabaseGuard.check(LOCAL, "jdbc:postgresql://127.0.0.1:49153/test?loggerLevel=OFF"))
				.doesNotThrowAnyException();
		assertThatCode(() -> TestDatabaseGuard.check(new String[0], null)).doesNotThrowAnyException();
	}

	@Test
	void aRemoteDatabaseSuchAsSupabaseIsRefused() {
		assertThatThrownBy(() -> TestDatabaseGuard.check(LOCAL,
				"jdbc:postgresql://aws-1-ap-southeast-1.pooler.supabase.com:5432/postgres?sslmode=require"))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("aws-1-ap-southeast-1.pooler.supabase.com");
	}

	@Test
	void theProdProfileIsRefused() {
		assertThatThrownBy(() -> TestDatabaseGuard.check(new String[] { "prod" }, null))
				.isInstanceOf(IllegalStateException.class).hasMessageContaining("prod");
	}

	@Test
	void theHostIsReadFromTheJdbcUrl() {
		assertThat(TestDatabaseGuard.hostOf("jdbc:postgresql://DB.Example.com:5432/x")).isEqualTo("db.example.com");
	}

}
