package com.incidentresponse.api.mcp;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.execution.ToolExecutionException;

import com.incidentresponse.api.investigations.InvestigationService;
import com.incidentresponse.api.tool_executions.ToolCall;
import com.incidentresponse.api.tool_executions.ToolExecutionStatus;

import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * One MCP tool as Spring AI sees it. Spring AI describes it to the model with getToolDefinition(),
 * and runs call() when the model asks for it.
 *
 * <p>Used instead of Spring AI's own SyncMcpToolCallback, which renames tools with a prefix, wraps
 * the server's JSON in a second, escaped layer, and aborts the whole conversation on arguments that
 * aren't valid JSON. Here the model gets the tool's own name, the server's text as it is, and every
 * failure as a ToolExecutionException, whose message Spring AI hands back to the model to act on.
 *
 * <p>Every call made for an investigation is recorded as a ToolExecution, whatever its outcome.
 */
public class McpToolCallback implements ToolCallback {

    /** The tool context key the investigation runner puts the investigation's id under. */
    public static final String INVESTIGATION_ID = "investigationId";

    private static final Logger log = LoggerFactory.getLogger(McpToolCallback.class);
    private static final TypeReference<Map<String, Object>> ARGUMENTS = new TypeReference<>() {
    };

    private final String server;
    private final McpSyncClient client;
    private final ToolDefinition definition;
    private final JsonMapper json;
    private final InvestigationService investigations;
    private final Duration timeout;

    public McpToolCallback(String server, McpSyncClient client, McpSchema.Tool tool, JsonMapper json,
        InvestigationService investigations, Duration timeout) {
        this.server = server;
        this.client = client;
        this.json = json;
        this.investigations = investigations;
        this.timeout = timeout;
        this.definition = ToolDefinition.builder()
            .name(tool.name())
            .description(tool.description() == null ? "" : tool.description())
            .inputSchema(json.writeValueAsString(tool.inputSchema()))
            .build();
    }

    /** The MCP server the tool comes from: logs, metrics or github. */
    public String server() {
        return server;
    }

    @Override
    public ToolDefinition getToolDefinition() {
        return definition;
    }

    /** Runs the tool outside an investigation, so nothing is recorded. */
    @Override
    public String call(String arguments) {
        return call(arguments, null);
    }

    /**
     * Runs the tool. arguments is the JSON object the model wrote, such as {"service":"shop"}.
     * toolContext comes from the investigation runner and is never shown to the model or the server.
     */
    @Override
    public String call(String arguments, ToolContext toolContext) {
        long startedAt = System.nanoTime();
        try {
            String result = execute(arguments);
            record(toolContext, arguments, ToolExecutionStatus.SUCCEEDED, result, null, startedAt);
            return result;
        } catch (ToolExecutionException ex) {
            // The tool itself said no: bad arguments, an unknown service and so on
            record(toolContext, arguments, ToolExecutionStatus.FAILED, null, ex.getMessage(), startedAt);
            throw ex;
        } catch (RuntimeException ex) {
            // The server: it went away during the call, or never answered
            boolean timedOut = McpToolDiscovery.isTimeout(ex);
            String message = timedOut
                ? "The " + server + " MCP server did not answer within " + timeout.toSeconds() + " seconds."
                : "The " + server + " MCP server could not be reached (" + McpToolDiscovery.describe(ex) + ").";
            record(toolContext, arguments, timedOut ? ToolExecutionStatus.TIMED_OUT : ToolExecutionStatus.FAILED,
                null, message, startedAt);
            throw failure(message);
        }
    }

    private String execute(String arguments) {
        McpSchema.CallToolResult result = client.callTool(new McpSchema.CallToolRequest(definition.name(), parse(arguments)));
        String text = text(result);
        if (Boolean.TRUE.equals(result.isError())) {
            throw failure(withoutRepeat(text));
        }
        return text;
    }

    /**
     * Saves the call under its investigation. A failure to save is logged, not thrown: the model
     * should still get its answer, and the investigation shouldn't fail over its own bookkeeping.
     */
    private void record(ToolContext toolContext, String input, ToolExecutionStatus status, String result, String error,
        long startedAt) {
        UUID investigationId = investigationId(toolContext);
        if (investigationId == null) {
            return;
        }
        long durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);
        try {
            investigations.recordToolExecution(investigationId,
                new ToolCall(server, definition.name(), input, status, result, error, durationMs));
        } catch (RuntimeException ex) {
            log.error("Could not record call to tool '{}' for investigation {}", definition.name(), investigationId, ex);
        }
    }

    private static UUID investigationId(ToolContext toolContext) {
        if (toolContext == null || toolContext.getContext() == null) {
            return null;
        }
        Object id = toolContext.getContext().get(INVESTIGATION_ID);
        return id instanceof UUID uuid ? uuid : null;
    }

    private Map<String, Object> parse(String arguments) {
        if (arguments == null || arguments.isBlank()) {
            return Map.of();
        }
        try {
            return json.readValue(arguments, ARGUMENTS);
        } catch (JacksonException ex) {
            throw failure("The arguments must be a JSON object, as described by the tool's input schema: "
                + ex.getOriginalMessage());
        }
    }

    /** Our servers answer with one text block; anything else (an image, say) is named rather than dropped silently. */
    private static String text(McpSchema.CallToolResult result) {
        if (result.content() == null || result.content().isEmpty()) {
            return "";
        }
        return result.content().stream()
            .map(content -> content instanceof McpSchema.TextContent text ? text.text() : "[" + content.type() + " content left out]")
            .collect(Collectors.joining("\n"));
    }

    /**
     * Spring AI's MCP server writes an error as its message, a line break, then its cause's message,
     * which for our tools is the same sentence again. The model only needs it once.
     */
    static String withoutRepeat(String text) {
        String[] lines = text.split("\n", 2);
        return lines.length == 2 && lines[0].strip().equals(lines[1].strip()) ? lines[0] : text;
    }

    private ToolExecutionException failure(String message) {
        return new ToolExecutionException(definition, new IllegalArgumentException(message));
    }
}
