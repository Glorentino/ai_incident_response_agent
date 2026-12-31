package com.incidentresponse.api.mcp;

import java.util.List;

/** What one MCP server offered when it was last asked. error is null when it answered. */
public record McpServerStatus(String server, boolean available, List<String> tools, String error) {
}
