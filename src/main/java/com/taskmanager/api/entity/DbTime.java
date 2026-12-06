package com.taskmanager.api.entity;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/** Current time at the precision PostgreSQL stores ({@code timestamptz} keeps microseconds). */
final class DbTime {

	private DbTime() {
	}

	static Instant now() {
		return Instant.now().truncatedTo(ChronoUnit.MICROS);
	}

}
