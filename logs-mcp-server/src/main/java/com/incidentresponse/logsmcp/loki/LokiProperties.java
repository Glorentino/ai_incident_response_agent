package com.incidentresponse.logsmcp.loki;

import java.net.URI;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Where Loki is, and which services' logs the tools are allowed to read. */
@ConfigurationProperties("loki")
public record LokiProperties(URI url, List<String> allowedServices) {
}
