package com.incidentresponse.api.investigations.dto;

import java.time.Instant;
import java.util.UUID;

import com.incidentresponse.api.investigations.Investigation;
import com.incidentresponse.api.investigations.InvestigationStatus;

public class InvestigationResponse {
    private final UUID id;
    private final UUID incidentId;
    private final InvestigationStatus status;
    private final String rootCause;
    private final String failureReason;
    private final Instant startedAt;
    private final Long durationMs;
    private final Instant createdAt;
    private final Instant completedAt;


    public InvestigationResponse(
        UUID id, UUID incidentId, InvestigationStatus status,
        String rootCause, String failureReason, Long durationMs,
        Instant startedAt, Instant createdAt, Instant completedAt
    )
    {
        this.id = id;
        this.incidentId = incidentId;
        this.status = status;
        this.rootCause = rootCause;
        this.failureReason = failureReason;
        this.durationMs = durationMs;
        this.startedAt = startedAt;
        this.createdAt = createdAt;
        this.completedAt = completedAt;
}

    public static InvestigationResponse from(Investigation investigation) {
        return new InvestigationResponse(
            investigation.getId(),
            investigation.getIncident().getId(),
            investigation.getStatus(),
            investigation.getRootCause(),
            investigation.getFailureReason(),
            investigation.getDurationMs(),
            investigation.getStartedAt(),
            investigation.getCreatedAt(),
            investigation.getCompletedAt()
        );
    }

    public UUID getId() { return id;}
    public UUID getIncidentId() { return incidentId; }
    public InvestigationStatus getStatus() { return status; }
    public String getRootCause() { return rootCause; }
    public String getFailureReason() { return failureReason; }
    public Long getDurationMs() { return durationMs; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getCompletedAt() { return completedAt; }

}
