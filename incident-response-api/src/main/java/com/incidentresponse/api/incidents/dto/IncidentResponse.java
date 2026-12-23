package com.incidentresponse.api.incidents.dto;

import java.time.Instant;
import java.util.UUID;

import com.incidentresponse.api.incidents.Incident;
import com.incidentresponse.api.incidents.IncidentStatus;
import com.incidentresponse.api.incidents.Severity;
import com.incidentresponse.api.monitored_services.Environment;

public class IncidentResponse {
    private final UUID id;
    private final UUID userId;
    private final UUID serviceId;
    private final String serviceName;
    private final String title;
    private final String description;
    private final Environment environment;
    private final Severity severity;
    private final IncidentStatus status;
    private final Instant createdAt;
    private final Instant updatedAt;

    public IncidentResponse(
        UUID id,
        UUID userId,
        UUID serviceId,
        String title,
        String description,
        String serviceName,
        Environment environment,
        Severity severity,
        IncidentStatus status,
        Instant createdAt,
        Instant updatedAt
    ) {
        this.id = id;
        this.userId = userId;
        this.serviceId = serviceId;
        this.title = title;
        this.description = description;
        this.serviceName = serviceName;
        this.environment = environment;
        this.severity = severity;
        this.status = status;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    /** Maps an entity to its API representation. getUser().getId() reads the FK without loading the User. */
    public static IncidentResponse from(Incident incident) {
        return new IncidentResponse(
            incident.getId(),
            incident.getUser().getId(),
            incident.getService().getId(),
            incident.getTitle(),
            incident.getDescription(),
            incident.getService().getName(),
            incident.getService().getEnvironment(),
            incident.getSeverity(),
            incident.getStatus(),
            incident.getCreatedAt(),
            incident.getUpdatedAt()
        );
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public UUID getServiceId() { return serviceId; }
    public String getTitle() { return title; }
    public String getDescription() { return description; }
    public String getServiceName() { return serviceName; }
    public Environment getEnvironment() { return environment; }
    public Severity getSeverity() { return severity; }
    public IncidentStatus getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
