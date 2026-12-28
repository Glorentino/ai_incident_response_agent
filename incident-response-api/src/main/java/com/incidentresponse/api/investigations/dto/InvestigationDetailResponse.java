package com.incidentresponse.api.investigations.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.incidentresponse.api.investigations.Investigation;
import com.incidentresponse.api.investigations.InvestigationStatus;
import com.incidentresponse.api.tool_executions.ToolExecution;
import com.incidentresponse.api.tool_executions.dto.ToolExecutionResponse;

public class InvestigationDetailResponse {
    private final UUID id;
    private final UUID incidentId;
    private final InvestigationStatus status;
    private final String rootCause;
    private final String failureReason;
    private final Instant startedAt;
    private final Long durationMs;
    private final Instant createdAt;
    private final Instant completedAt;
    private final List<ToolExecutionResponse> toolExecutions;

    public InvestigationDetailResponse(
        UUID id, UUID incidentId, InvestigationStatus status,
        String rootCause, String failureReason, Long durationMs,
        Instant startedAt, Instant createdAt, Instant completedAt,
        List<ToolExecutionResponse> toolExecutions)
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
        this.toolExecutions = toolExecutions;
    }

    public static InvestigationDetailResponse from(Investigation investigation,  List<ToolExecution> executions) {
        return new InvestigationDetailResponse(
            investigation.getId(),
            investigation.getIncident().getId(),
            investigation.getStatus(),
            investigation.getRootCause(),
            investigation.getFailureReason(),
            investigation.getDurationMs(),
            investigation.getStartedAt(),
            investigation.getCreatedAt(),
            investigation.getCompletedAt(),
            executions.stream().map(ToolExecutionResponse::from).toList()
        );
    }

    public UUID getId() { return id; }
    public UUID getIncidentId() { return incidentId; }
    public InvestigationStatus getStatus() { return status; }
    public String getRootCause() { return rootCause; }
    public String getFailureReason() { return failureReason; }
    public Long getDurationMs() { return durationMs; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getCompletedAt() { return completedAt; }
    public List<ToolExecutionResponse> getToolExecutions() { return toolExecutions; }
}

