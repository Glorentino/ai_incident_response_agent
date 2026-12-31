package com.incidentresponse.api.mcp;

import java.net.ConnectException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import com.incidentresponse.api.investigations.InvestigationService;

import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import tools.jackson.databind.json.JsonMapper;

/**
 * Asks each configured MCP server which tools it offers. Servers are asked one by one, so a server
 * that is down only loses its own tools; it is asked again on the next call, so it is back as soon
 * as it answers.
 */
@Service
public class McpToolDiscovery {

    private static final Logger log = LoggerFactory.getLogger(McpToolDiscovery.class);

    private final List<McpSyncClient> clients;
    private final JsonMapper json;
    private final InvestigationService investigations;
    private final Duration timeout;

    /**
     * clients: one per connection in spring.ai.mcp.client.streamable-http.connections, none when MCP is
     * disabled. timeout: how long the MCP client waits for any answer, so also how long one tool call may take.
     */
    @Autowired
    public McpToolDiscovery(ObjectProvider<List<McpSyncClient>> clients, JsonMapper json,
        InvestigationService investigations, @Value("${spring.ai.mcp.client.request-timeout:20s}") Duration timeout) {
        this(clients.getIfAvailable(List::of), json, investigations, timeout);
    }

    McpToolDiscovery(List<McpSyncClient> clients, JsonMapper json, InvestigationService investigations, Duration timeout) {
        this.clients = List.copyOf(clients);
        this.json = json;
        this.investigations = investigations;
        this.timeout = timeout;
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

    /**
     * The tools to offer the model, from every server that answers now. Called for each investigation,
     * not once at startup, so a server that was down earlier is back in as soon as it answers.
     */
    public List<ToolCallback> toolCallbacks() {
        Map<String, ToolCallback> byName = new LinkedHashMap<>();
        for (DiscoveredServer server : discover()) {
            if (!server.available()) {
                log.warn("MCP server '{}' unavailable ({}); continuing without its tools", server.name(), server.error());
                continue;
            }
            for (McpSchema.Tool tool : server.tools()) {
                McpToolCallback callback = new McpToolCallback(server.name(), server.client(), tool, json, investigations, timeout);
                // The model calls tools by name, so two tools with one name couldn't be told apart
                ToolCallback earlier = byName.putIfAbsent(tool.name(), callback);
                if (earlier != null) {
                    log.warn("MCP server '{}' offers tool '{}', which server '{}' already offers; leaving the second one out",
                        server.name(), tool.name(), ((McpToolCallback) earlier).server());
                }
            }
        }
        return List.copyOf(byName.values());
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

    /** Whether the server simply didn't answer in time, as opposed to refusing or failing. */
    static boolean isTimeout(Throwable ex) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause() == cause ? null : cause.getCause()) {
            if (cause instanceof HttpTimeoutException || cause instanceof TimeoutException) {
                return true;
            }
        }
        return false;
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
