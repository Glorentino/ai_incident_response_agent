package com.incidentresponse.api.tool_executions.dto;

import java.time.Instant;
import java.util.UUID;

import com.incidentresponse.api.tool_executions.ToolExecution;

public class ToolExecutionResponse {
    private final UUID id;
    private final String toolName;
    private final String input;
    private final String result;
    private final Long durationMs;
    private final Instant createdAt;

    public ToolExecutionResponse(
            UUID id, String toolName, String input,
            String result, Long durationMs, Instant createdAt)
        {
            this.id = id;
            this.toolName = toolName;
            this.input = input;
            this.result = result;
            this.durationMs = durationMs;
            this.createdAt = createdAt;
    }

    public static ToolExecutionResponse from(ToolExecution execution) {
        return new ToolExecutionResponse(
            execution.getId(),
            execution.getToolName(),
            execution.getInput(),
            execution.getResult(),
            execution.getDurationMs(),
            execution.getCreatedAt()
        );
    }

    public UUID getId() {return id;}
    public String getToolName() {return toolName;}
    public String getInput() {return input;}
    public String getResult() {return result;}
    public Long getDurationMs() {return durationMs;}
    public Instant getCreatedAt() {return createdAt;}
}
