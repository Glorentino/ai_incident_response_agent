package com.incidentresponse.api.tool_executions.dto;

import java.time.Instant;
import java.util.UUID;

import com.incidentresponse.api.tool_executions.ToolExecution;
import com.incidentresponse.api.tool_executions.ToolExecutionStatus;

public class ToolExecutionResponse {
    private final UUID id;
    private final String server;
    private final String toolName;
    private final String input;
    private final ToolExecutionStatus status;
    private final String result;
    private final String error;
    private final Long durationMs;
    private final Instant createdAt;

    public ToolExecutionResponse(
            UUID id, String server, String toolName, String input, ToolExecutionStatus status,
            String result, String error, Long durationMs, Instant createdAt)
        {
            this.id = id;
            this.server = server;
            this.toolName = toolName;
            this.input = input;
            this.status = status;
            this.result = result;
            this.error = error;
            this.durationMs = durationMs;
            this.createdAt = createdAt;
    }

    public static ToolExecutionResponse from(ToolExecution execution) {
        return new ToolExecutionResponse(
            execution.getId(),
            execution.getServer(),
            execution.getToolName(),
            execution.getInput(),
            execution.getStatus(),
            execution.getResult(),
            execution.getError(),
            execution.getDurationMs(),
            execution.getCreatedAt()
        );
    }

    public UUID getId() {return id;}
    public String getServer() {return server;}
    public String getToolName() {return toolName;}
    public String getInput() {return input;}
    public ToolExecutionStatus getStatus() {return status;}
    public String getResult() {return result;}
    public String getError() {return error;}
    public Long getDurationMs() {return durationMs;}
    public Instant getCreatedAt() {return createdAt;}
}
