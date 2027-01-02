package com.incidentresponse.api.monitored_services;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/**
 * Where the agent finds a service's data: the values it passes to the MCP tools.
 * Each one is optional; a service without a GitHub repository is investigated without the GitHub tools.
 *
 * @param logService       the service name the logs server searches, for example "shop"
 * @param metricsJob       the service name the metrics server queries, for example "shop"
 * @param githubRepository the service's code on GitHub as owner/name, for example "Glorentino/shop-service"
 */
@Embeddable
public record Integrations(
    @Column(name = "log_service") String logService,
    @Column(name = "metrics_job") String metricsJob,
    @Column(name = "github_repository") String githubRepository) {

    public static final Integrations NONE = new Integrations(null, null, null);
}
