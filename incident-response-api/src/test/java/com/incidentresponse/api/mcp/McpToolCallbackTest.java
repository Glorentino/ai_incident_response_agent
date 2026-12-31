package com.incidentresponse.api.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.net.ConnectException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeoutException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.execution.ToolExecutionException;

import com.incidentresponse.api.investigations.InvestigationService;
import com.incidentresponse.api.tool_executions.ToolCall;
import com.incidentresponse.api.tool_executions.ToolExecutionStatus;

import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import tools.jackson.databind.json.JsonMapper;

class McpToolCallbackTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final UUID INVESTIGATION_ID = UUID.randomUUID();

    private static final McpSchema.Tool ERROR_RATE = McpSchema.Tool.builder()
        .name("get_error_rate")
        .description("Shows how many requests failed")
        .inputSchema(new McpSchema.JsonSchema("object",
            Map.of("service", Map.of("type", "string")), List.of("service"), null, null, null))
        .build();

    private McpSyncClient client;
    private InvestigationService investigations;
    private McpToolCallback callback;

    @BeforeEach
    void setUp() {
        client = mock(McpSyncClient.class);
        investigations = mock(InvestigationService.class);
        callback = new McpToolCallback("metrics", client, ERROR_RATE, JSON, investigations, Duration.ofSeconds(15));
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

    // --- recording and failures (step 4) ---

    @Test
    void aCallThatSucceeds_isRecordedWithItsResult() {
        when(client.callTool(any())).thenReturn(result(false, "{\"summary\":\"No failed requests\"}"));

        callback.call("{\"service\":\"shop\"}", investigation());

        ToolCall recorded = recordedCall();
        assertThat(recorded.server()).isEqualTo("metrics");
        assertThat(recorded.toolName()).isEqualTo("get_error_rate");
        assertThat(recorded.input()).isEqualTo("{\"service\":\"shop\"}");
        assertThat(recorded.status()).isEqualTo(ToolExecutionStatus.SUCCEEDED);
        assertThat(recorded.result()).isEqualTo("{\"summary\":\"No failed requests\"}");
        assertThat(recorded.error()).isNull();
        assertThat(recorded.durationMs()).isNotNegative();
    }

    @Test
    void anErrorFromTheTool_isRecordedAsFailed_withWhatTheModelWasTold() {
        String error = "Unknown service 'nope'. Available: shop";
        when(client.callTool(any())).thenReturn(result(true, error + "\n" + error));

        assertThatThrownBy(() -> callback.call("{\"service\":\"nope\"}", investigation()))
            .isInstanceOf(ToolExecutionException.class);

        ToolCall recorded = recordedCall();
        assertThat(recorded.status()).isEqualTo(ToolExecutionStatus.FAILED);
        assertThat(recorded.result()).isNull();
        assertThat(recorded.error()).isEqualTo(error);
    }

    /** Before step 4 this exception escaped the callback and ended the whole investigation. */
    @Test
    void aServerThatGoesAway_isReportedToTheModel_andRecordedAsFailed() {
        when(client.callTool(any())).thenThrow(new RuntimeException("Request failed", new ConnectException()));

        assertThatThrownBy(() -> callback.call("{\"service\":\"shop\"}", investigation()))
            .isInstanceOf(ToolExecutionException.class)
            .hasMessage("The metrics MCP server could not be reached (Connection refused).");

        assertThat(recordedCall().status()).isEqualTo(ToolExecutionStatus.FAILED);
        assertThat(recordedCall().error()).isEqualTo("The metrics MCP server could not be reached (Connection refused).");
    }

    @Test
    void aServerThatDoesNotAnswerInTime_isReportedAsTimedOut() {
        when(client.callTool(any())).thenThrow(new RuntimeException(new TimeoutException("Did not observe any item")));

        assertThatThrownBy(() -> callback.call("{\"service\":\"shop\"}", investigation()))
            .isInstanceOf(ToolExecutionException.class)
            .hasMessage("The metrics MCP server did not answer within 15 seconds.");

        assertThat(recordedCall().status()).isEqualTo(ToolExecutionStatus.TIMED_OUT);
    }

    @Test
    void argumentsThatAreNotJson_areRecordedAsFailed() {
        assertThatThrownBy(() -> callback.call("service=shop", investigation()))
            .isInstanceOf(ToolExecutionException.class);

        assertThat(recordedCall().status()).isEqualTo(ToolExecutionStatus.FAILED);
        assertThat(recordedCall().input()).isEqualTo("service=shop");
    }

    @Test
    void outsideAnInvestigation_nothingIsRecorded() {
        when(client.callTool(any())).thenReturn(result(false, "ok"));

        callback.call("{\"service\":\"shop\"}");
        callback.call("{\"service\":\"shop\"}", new ToolContext(Map.of()));
        callback.call("{\"service\":\"shop\"}", new ToolContext(Map.of(McpToolCallback.INVESTIGATION_ID, "not-a-uuid")));

        verifyNoInteractions(investigations);
    }

    /** Losing one row of bookkeeping is better than failing the investigation over it. */
    @Test
    void aFailureToRecord_doesNotFailTheCall() {
        when(client.callTool(any())).thenReturn(result(false, "ok"));
        doThrow(new IllegalStateException("database is down")).when(investigations).recordToolExecution(any(), any());

        assertThat(callback.call("{\"service\":\"shop\"}", investigation())).isEqualTo("ok");
    }

    private static ToolContext investigation() {
        return new ToolContext(Map.of(McpToolCallback.INVESTIGATION_ID, INVESTIGATION_ID));
    }

    private ToolCall recordedCall() {
        ArgumentCaptor<ToolCall> call = ArgumentCaptor.forClass(ToolCall.class);
        verify(investigations).recordToolExecution(eq(INVESTIGATION_ID), call.capture());
        return call.getValue();
    }

    private static McpSchema.CallToolResult result(boolean isError, String text) {
        return McpSchema.CallToolResult.builder().addTextContent(text).isError(isError).build();
    }
}
