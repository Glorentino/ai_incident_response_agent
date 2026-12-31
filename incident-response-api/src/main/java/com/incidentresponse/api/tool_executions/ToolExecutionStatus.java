package com.incidentresponse.api.tool_executions;

/** How a tool call ended. */
public enum ToolExecutionStatus {
    /** The tool answered. */
    SUCCEEDED,
    /** The tool reported an error, or its server couldn't be reached. */
    FAILED,
    /** The server didn't answer in time. */
    TIMED_OUT
}
