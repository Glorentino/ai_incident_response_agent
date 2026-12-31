package com.incidentresponse.api.tool_executions;

/**
 * One finished tool call, ready to be recorded. result is what the tool returned and error what
 * the agent was told instead; exactly one of them is set.
 */
public record ToolCall(
    String server,
    String toolName,
    String input,
    ToolExecutionStatus status,
    String result,
    String error,
    long durationMs) {
}
