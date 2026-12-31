package com.incidentresponse.api.mcp;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Shows which MCP servers the agent can use right now, and their tools. */
@RestController
@RequestMapping("/api/mcp")
public class McpController {
    private final McpToolDiscovery discovery;

    public McpController(McpToolDiscovery discovery) {
        this.discovery = discovery;
    }

    @GetMapping("/servers")
    public ResponseEntity<List<McpServerStatus>> getServers() {
        return ResponseEntity.ok(discovery.status());
    }
}
