package com.taskmanager.api;

import jakarta.annotation.PostConstruct;
import java.util.TimeZone;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class TaskManagerApiApplication {

	public static void main(String[] args) {
		SpringApplication.run(TaskManagerApiApplication.class, args);
	}

	/** The spec requires UTC for timestamps and for defining "today". */
	@PostConstruct
	void useUtc() {
		TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
	}

}
