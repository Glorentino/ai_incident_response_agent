package com.incidentresponse.api.mcp;

import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.execution.ToolExecutionException;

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
 */
public class McpToolCallback implements ToolCallback {

    private static final TypeReference<Map<String, Object>> ARGUMENTS = new TypeReference<>() {
    };

    private final String server;
    private final McpSyncClient client;
    private final ToolDefinition definition;
    private final JsonMapper json;

    public McpToolCallback(String server, McpSyncClient client, McpSchema.Tool tool, JsonMapper json) {
        this.server = server;
        this.client = client;
        this.json = json;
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

    /** Runs the tool. arguments is the JSON object the model wrote, such as {"service":"shop"}. */
    @Override
    public String call(String arguments) {
        McpSchema.CallToolResult result = client.callTool(new McpSchema.CallToolRequest(definition.name(), parse(arguments)));
        String text = text(result);
        if (Boolean.TRUE.equals(result.isError())) {
            throw failure(withoutRepeat(text));
        }
        return text;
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
