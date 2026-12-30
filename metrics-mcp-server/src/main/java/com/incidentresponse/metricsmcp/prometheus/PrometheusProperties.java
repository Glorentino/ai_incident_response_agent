package com.incidentresponse.metricsmcp.prometheus;

import java.net.URI;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Where Prometheus is, and which services (Prometheus jobs) the tools are allowed to read. */
@ConfigurationProperties("prometheus")
public record PrometheusProperties(URI url, List<String> allowedServices) {
}
