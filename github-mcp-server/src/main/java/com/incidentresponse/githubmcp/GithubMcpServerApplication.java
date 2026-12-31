package com.incidentresponse.githubmcp;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class GithubMcpServerApplication {

	public static void main(String[] args) {
		SpringApplication.run(GithubMcpServerApplication.class, args);
	}

}
