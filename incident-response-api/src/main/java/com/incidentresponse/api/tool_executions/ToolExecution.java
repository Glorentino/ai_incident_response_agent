package com.incidentresponse.api.tool_executions;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import com.incidentresponse.api.investigations.Investigation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** A record of one tool call made during an investigation. Written once and never changed, so it has no setters. */
@Entity
@Table(name = "tool_executions")
public class ToolExecution {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "investigation_id", nullable = false)
    private Investigation investigation;

    /** The MCP server the tool came from: logs, metrics or github. */
    @Column(name = "server")
    private String server;

    @Column(name = "tool_name", nullable = false)
    private String toolName;

    /** The arguments the agent passed to the tool, as JSON. */
    @Column(name = "input", columnDefinition = "text")
    private String input;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private ToolExecutionStatus status;

    /** What the tool returned. Null when the call failed. */
    @Column(name = "result", columnDefinition = "text")
    private String result;

    /** What the agent was told instead of a result. Null when the call succeeded. */
    @Column(name = "error", columnDefinition = "text")
    private String error;

    /** Duration in milliseconds. */
    @Column(name = "duration_ms")
    private Long durationMs;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ToolExecution() {}

    public ToolExecution(Investigation investigation, ToolCall call) {
        this.investigation = investigation;
        this.server = call.server();
        this.toolName = call.toolName();
        this.input = call.input();
        this.status = call.status();
        this.result = call.result();
        this.error = call.error();
        this.durationMs = call.durationMs();
    }

    public UUID getId() { return id; }
    public Investigation getInvestigation() { return investigation; }
    public String getServer() { return server; }
    public String getToolName() { return toolName; }
    public ToolExecutionStatus getStatus() { return status; }
    public String getError() { return error; }
    public String getInput() { return input; }
    public String getResult() { return result; }
    public Long getDurationMs() { return durationMs; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
