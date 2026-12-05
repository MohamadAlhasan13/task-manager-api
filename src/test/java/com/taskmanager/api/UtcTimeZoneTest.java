package com.taskmanager.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.TimeZone;
import org.junit.jupiter.api.Test;

/** The default time zone is UTC as soon as the application class is loaded. */
class UtcTimeZoneTest {

	@Test
	void loadingTheApplicationClassSetsUtc() throws Exception {
		Class.forName(TaskManagerApiApplication.class.getName());
		assertThat(TimeZone.getDefault().getID()).isEqualTo("UTC");
	}

}
