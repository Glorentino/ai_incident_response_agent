package com.incidentresponse.metricsmcp;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class MetricsMcpServerApplication {

	public static void main(String[] args) {
		SpringApplication.run(MetricsMcpServerApplication.class, args);
	}

}
