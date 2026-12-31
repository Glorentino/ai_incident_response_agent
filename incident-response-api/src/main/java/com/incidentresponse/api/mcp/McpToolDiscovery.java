package com.incidentresponse.api.mcp;

import java.net.ConnectException;
import java.net.http.HttpTimeoutException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeoutException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;

/**
 * Asks each configured MCP server which tools it offers. Servers are asked one by one, so a server
 * that is down only loses its own tools; it is asked again on the next call, so it is back as soon
 * as it answers.
 */
@Service
public class McpToolDiscovery {

    private static final Logger log = LoggerFactory.getLogger(McpToolDiscovery.class);

    private final List<McpSyncClient> clients;

    /** One client per connection in spring.ai.mcp.client.streamable-http.connections; none when MCP is disabled. */
    @Autowired
    public McpToolDiscovery(ObjectProvider<List<McpSyncClient>> clients) {
        this(clients.getIfAvailable(List::of));
    }

    McpToolDiscovery(List<McpSyncClient> clients) {
        this.clients = List.copyOf(clients);
    }

    /** One server's tools, or why it couldn't be asked. */
    public record DiscoveredServer(String name, McpSyncClient client, List<McpSchema.Tool> tools, String error) {

        public boolean available() {
            return error == null;
        }
    }

    public List<DiscoveredServer> discover() {
        List<DiscoveredServer> servers = new ArrayList<>();
        for (McpSyncClient client : clients) {
            String name = serverName(client);
            try {
                // Connects first if this client hasn't yet, or if the server was down last time
                servers.add(new DiscoveredServer(name, client, client.listTools().tools(), null));
            } catch (RuntimeException ex) {
                servers.add(new DiscoveredServer(name, client, List.of(), describe(ex)));
            }
        }
        return servers;
    }

    public List<McpServerStatus> status() {
        return discover().stream()
            .map(server -> new McpServerStatus(server.name(), server.available(),
                server.tools().stream().map(McpSchema.Tool::name).sorted().toList(), server.error()))
            .toList();
    }

    /** Reports what is reachable once the API is up. Never fails startup: a missing server is only a warning. */
    @EventListener(ApplicationReadyEvent.class)
    public void logAvailableTools() {
        for (McpServerStatus server : status()) {
            // The names go in the message itself: this app logs plain text, which doesn't show key-value fields
            if (server.available()) {
                int count = server.tools().size();
                log.info("MCP server '{}' connected with {} {}: {}", server.server(), count, count == 1 ? "tool" : "tools", server.tools());
            } else {
                log.warn("MCP server '{}' unavailable ({}); its tools are left out until it answers",
                    server.server(), server.error());
            }
        }
    }

    /**
     * Spring AI names each client "<client name> - <connection key>", so the key from application.yaml
     * (logs, metrics, github) is the part after the last " - ".
     */
    static String serverName(McpSyncClient client) {
        String name = client.getClientInfo().name();
        int separator = name.lastIndexOf(" - ");
        return separator < 0 ? name : name.substring(separator + 3);
    }

    /**
     * Why a server couldn't be asked, in a few words. The wrapper only says that it failed; the cause
     * says why, but Java's connection errors often carry no message, so the common ones are named here.
     */
    static String describe(Throwable ex) {
        String deepestMessage = null;
        for (Throwable cause = ex; cause != null; cause = cause.getCause() == cause ? null : cause.getCause()) {
            if (cause instanceof ConnectException) {
                return "Connection refused";
            }
            if (cause instanceof HttpTimeoutException || cause instanceof TimeoutException) {
                return "Timed out";
            }
            if (cause.getMessage() != null && !cause.getMessage().isBlank()) {
                deepestMessage = cause.getMessage();
            }
            if (cause.getCause() == null) {
                return deepestMessage != null ? deepestMessage : cause.getClass().getSimpleName();
            }
        }
        return deepestMessage;
    }
}
