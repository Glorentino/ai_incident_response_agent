package com.incidentresponse.api;

import org.springframework.boot.SpringApplication;

public class TestIncidentResponseApiApplication {

	public static void main(String[] args) {
		SpringApplication.from(IncidentResponseApiApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
