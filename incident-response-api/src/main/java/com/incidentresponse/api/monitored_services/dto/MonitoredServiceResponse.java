package com.incidentresponse.api.monitored_services.dto;

import java.time.Instant;
import java.util.UUID;

import com.incidentresponse.api.monitored_services.Environment;
import com.incidentresponse.api.monitored_services.Integrations;
import com.incidentresponse.api.monitored_services.MonitoredService;

public class MonitoredServiceResponse {
    private UUID id;
    private String name;
    private Environment environment;
    private Integrations integrations;
    private Instant createdAt;
    private Instant updatedAt;

    public MonitoredServiceResponse(
        UUID id,
        String name,
        Environment environment,
        Integrations integrations,
        Instant createdAt,
        Instant updatedAt
    ) {
        this.id = id;
        this.name = name;
        this.environment = environment;
        this.integrations = integrations;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public static MonitoredServiceResponse from(MonitoredService monitoredService) {
        return new MonitoredServiceResponse(
            monitoredService.getId(),
            monitoredService.getName(),
            monitoredService.getEnvironment(),
            monitoredService.getIntegrations(),
            monitoredService.getCreatedAt(),
            monitoredService.getUpdatedAt()
        );
    }


    public UUID getId() {return id;}
    public String getName() { return name; }
    public Environment getEnvironment() { return environment; }
    public Integrations getIntegrations() { return integrations; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
