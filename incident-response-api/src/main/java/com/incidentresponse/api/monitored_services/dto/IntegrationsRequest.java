package com.incidentresponse.api.monitored_services.dto;

import com.incidentresponse.api.monitored_services.Integrations;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Where the agent finds a service's data. Leave a field out (or send null) for "none".
 * These values end up inside LogQL and PromQL queries and a GitHub URL on the MCP servers, which
 * check them too; rejecting anything unusual here as well is defence in depth.
 */
public class IntegrationsRequest {
    
    @Size(max = 100) // matches the column length in V8
    @Pattern(regexp = "[A-Za-z0-9._-]+", message = "may contain only letters, digits, '.', '_' and '-'")
    private String logService;

    @Size(max = 100)
    @Pattern(regexp = "[A-Za-z0-9._-]+", message = "may contain only letters, digits, '.', '_' and '-'")
    private String metricsJob;

    @Size(max = 140) // GitHub allows 39 characters for the owner and 100 for the name
    @Pattern(regexp = "[A-Za-z0-9-]+/[A-Za-z0-9._-]+", message = "must be owner/name, for example Glorentino/shop-service")
    private String githubRepository;

    public String getLogService() { return logService; }
    public String getMetricsJob() { return metricsJob; }
    public String getGithubRepository() { return githubRepository; }

    public Integrations toIntegrations() {
        return new Integrations(logService, metricsJob, githubRepository);
    }
}
