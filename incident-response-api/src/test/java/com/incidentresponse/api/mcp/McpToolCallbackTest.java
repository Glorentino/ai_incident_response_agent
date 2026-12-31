package com.incidentresponse.api.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.tool.execution.ToolExecutionException;

import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import tools.jackson.databind.json.JsonMapper;

class McpToolCallbackTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static final McpSchema.Tool ERROR_RATE = McpSchema.Tool.builder()
        .name("get_error_rate")
        .description("Shows how many requests failed")
        .inputSchema(new McpSchema.JsonSchema("object",
            Map.of("service", Map.of("type", "string")), List.of("service"), null, null, null))
        .build();

    private McpSyncClient client;
    private McpToolCallback callback;

    @BeforeEach
    void setUp() {
        client = mock(McpSyncClient.class);
        callback = new McpToolCallback("metrics", client, ERROR_RATE, JSON);
    }

    @Test
    void describesTheToolToTheModel_underItsOwnName() {
        assertThat(callback.getToolDefinition().name()).isEqualTo("get_error_rate");
        assertThat(callback.getToolDefinition().description()).isEqualTo("Shows how many requests failed");
        assertThat(JSON.readTree(callback.getToolDefinition().inputSchema()).path("required").get(0).asString())
            .isEqualTo("service");
        assertThat(callback.server()).isEqualTo("metrics");
    }

    @Test
    void passesTheModelsArguments_andReturnsTheServersTextAsItIs() {
        when(client.callTool(any())).thenReturn(result(false, "{\"summary\":\"No failed requests\"}"));

        assertThat(callback.call("{\"service\":\"shop\",\"minutes\":5}")).isEqualTo("{\"summary\":\"No failed requests\"}");

        ArgumentCaptor<McpSchema.CallToolRequest> request = ArgumentCaptor.forClass(McpSchema.CallToolRequest.class);
        verify(client).callTool(request.capture());
        assertThat(request.getValue().name()).isEqualTo("get_error_rate");
        assertThat(request.getValue().arguments()).isEqualTo(Map.of("service", "shop", "minutes", 5));
    }

    @Test
    void noArguments_areSentAsAnEmptyObject() {
        when(client.callTool(any())).thenReturn(result(false, "ok"));

        callback.call("");

        ArgumentCaptor<McpSchema.CallToolRequest> request = ArgumentCaptor.forClass(McpSchema.CallToolRequest.class);
        verify(client).callTool(request.capture());
        assertThat(request.getValue().arguments()).isEmpty();
    }

    /** Spring AI hands the exception's message back to the model, so it must say what to fix, once. */
    @Test
    void anErrorFromTheTool_becomesAToolExecutionException_withTheMessageOnce() {
        String error = "Unknown service 'nope'. Available: shop";
        when(client.callTool(any())).thenReturn(result(true, error + "\n" + error));

        assertThatThrownBy(() -> callback.call("{\"service\":\"nope\"}"))
            .isInstanceOfSatisfying(ToolExecutionException.class, ex -> {
                assertThat(ex.getMessage()).isEqualTo(error);
                assertThat(ex.getToolDefinition().name()).isEqualTo("get_error_rate");
            });
    }

    /** Spring AI's own adapter throws IllegalStateException here, which would end the whole investigation. */
    @Test
    void argumentsThatAreNotJson_areRefused_withoutCallingTheServer() {
        assertThatThrownBy(() -> callback.call("service=shop"))
            .isInstanceOf(ToolExecutionException.class)
            .hasMessageStartingWith("The arguments must be a JSON object");
        verify(client, never()).callTool(any());
    }

    @Test
    void contentThatIsNotText_isNamed_ratherThanDroppedSilently() {
        when(client.callTool(any())).thenReturn(McpSchema.CallToolResult.builder()
            .addTextContent("chart below")
            .addContent(new McpSchema.ImageContent(null, "aGVsbG8=", "image/png"))
            .isError(false)
            .build());

        assertThat(callback.call("{\"service\":\"shop\"}")).isEqualTo("chart below\n[image content left out]");
    }

    @Test
    void withoutRepeat_keepsTwoDifferentLines() {
        assertThat(McpToolCallback.withoutRepeat("Timed out\nTimed out")).isEqualTo("Timed out");
        assertThat(McpToolCallback.withoutRepeat("Bad input\nCaused by: x")).isEqualTo("Bad input\nCaused by: x");
        assertThat(McpToolCallback.withoutRepeat("One line")).isEqualTo("One line");
    }

    private static McpSchema.CallToolResult result(boolean isError, String text) {
        return McpSchema.CallToolResult.builder().addTextContent(text).isError(isError).build();
    }
}
