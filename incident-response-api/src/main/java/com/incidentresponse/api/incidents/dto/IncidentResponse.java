package com.incidentresponse.api.incidents.dto;

import java.time.Instant;
import java.util.UUID;

import com.incidentresponse.api.incidents.Incident;
import com.incidentresponse.api.incidents.Severity;
import com.incidentresponse.api.shared.Status;

public class IncidentResponse {
    private UUID id;
    private UUID userId;
    private String service;
    private Severity severity;
    private Status status;
    private Instant createdAt;
    private Instant updatedAt;

    public IncidentResponse(
        UUID id,
        UUID userId,
        String service,
        Severity severity,
        Status status,
        Instant createdAt,
        Instant updatedAt
    ) {
        this.id = id;
        this.userId = userId;
        this.service = service;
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
            incident.getService(),
            incident.getSeverity(),
            incident.getStatus(),
            incident.getCreatedAt(),
            incident.getUpdatedAt()
        );
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public String getService() { return service; }
    public Severity getSeverity() { return severity; }
    public Status getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
