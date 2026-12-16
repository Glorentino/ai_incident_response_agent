package com.incidentresponse.api.incidents.dto;

import java.time.Instant;
import java.util.UUID;

import com.incidentresponse.api.incidents.Incident;
import com.incidentresponse.api.incidents.IncidentStatus;
import com.incidentresponse.api.incidents.Severity;
import com.incidentresponse.api.monitored_services.Environment;

public class IncidentResponse {
    private UUID id;
    private UUID userId;
    private UUID serviceId;
    private String serviceName;
    private Environment environment;
    private Severity severity;
    private IncidentStatus status;
    private Instant createdAt;
    private Instant updatedAt;

    public IncidentResponse(
        UUID id,
        UUID userId,
        UUID serviceId,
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
    public String getServiceName() { return serviceName; }
    public Environment getEnvironment() { return environment; }
    public Severity getSeverity() { return severity; }
    public IncidentStatus getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
