package com.taskmanager.api;

import java.util.TimeZone;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class TaskManagerApiApplication {

	/*
	 * The spec requires UTC for timestamps and for defining "today". Set when the class loads,
	 * i.e. before Spring creates the datasource, Hibernate or Jackson, both from main() and in
	 * @SpringBootTest tests. (A @PostConstruct hook ran too late, after the datasource existed.)
	 * Hibernate additionally writes in UTC via hibernate.jdbc.time_zone.
	 */
	static {
		TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
	}

	public static void main(String[] args) {
		SpringApplication.run(TaskManagerApiApplication.class, args);
	}

}
