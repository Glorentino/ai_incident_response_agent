package com.incidentresponse.api.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.net.ConnectException;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;

import org.junit.jupiter.api.Test;

import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import tools.jackson.databind.json.JsonMapper;

class McpToolDiscoveryTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Test
    void listsEachServersTools_underItsConnectionName() {
        McpToolDiscovery discovery = discoveryOf(
            client("logs", () -> tools("search_application_logs")),
            client("metrics", () -> tools("get_response_latency", "get_error_rate")));

        assertThat(discovery.status()).containsExactly(
            new McpServerStatus("logs", true, List.of("search_application_logs"), null),
            new McpServerStatus("metrics", true, List.of("get_error_rate", "get_response_latency"), null));
    }

    /** Spring AI's own combined list would fail as a whole here and lose every tool. */
    @Test
    void aServerThatIsDown_losesOnlyItsOwnTools() {
        McpToolDiscovery discovery = discoveryOf(
            client("logs", () -> tools("search_application_logs")),
            client("github", () -> {
                // The chain the HTTP client really throws: a ConnectException without a message, caused by a closed channel
                ConnectException refused = new ConnectException();
                refused.initCause(new java.nio.channels.ClosedChannelException());
                throw new RuntimeException("Client failed to initialize listing tools", new RuntimeException(refused));
            }));

        assertThat(discovery.status()).containsExactly(
            new McpServerStatus("logs", true, List.of("search_application_logs"), null),
            new McpServerStatus("github", false, List.of(), "Connection refused"));
    }

    @Test
    void aServerThatComesBack_isListedAgain_onTheNextCall() {
        boolean[] up = { false };
        McpToolDiscovery discovery = discoveryOf(client("github", () -> {
            if (!up[0]) {
                throw new RuntimeException(new ConnectException());
            }
            return tools("get_recent_commits");
        }));

        assertThat(discovery.status().get(0).error()).isEqualTo("Connection refused");
        up[0] = true;
        assertThat(discovery.status().get(0).tools()).containsExactly("get_recent_commits");
    }

    @Test
    void toolCallbacks_comeFromEveryServerThatAnswers() {
        McpToolDiscovery discovery = discoveryOf(
            client("logs", () -> tools("search_application_logs")),
            client("github", () -> {
                throw new RuntimeException(new ConnectException());
            }),
            client("metrics", () -> tools("get_error_rate")));

        assertThat(discovery.toolCallbacks())
            .extracting(callback -> callback.getToolDefinition().name(), callback -> ((McpToolCallback) callback).server())
            .containsExactly(tuple("search_application_logs", "logs"), tuple("get_error_rate", "metrics"));
    }

    /** The model calls a tool by its name alone, so a second tool with the same name is left out. */
    @Test
    void toolCallbacks_keepOnlyTheFirstToolOfAName() {
        McpToolDiscovery discovery = discoveryOf(
            client("logs", () -> tools("search_application_logs")),
            client("other", () -> tools("search_application_logs", "get_recent_commits")));

        assertThat(discovery.toolCallbacks())
            .extracting(callback -> callback.getToolDefinition().name(), callback -> ((McpToolCallback) callback).server())
            .containsExactly(tuple("search_application_logs", "logs"), tuple("get_recent_commits", "other"));
    }

    @Test
    void describe_namesTheUsefulCause() {
        assertThat(McpToolDiscovery.describe(new RuntimeException("Client failed", new ConnectException())))
            .isEqualTo("Connection refused");
        assertThat(McpToolDiscovery.describe(new RuntimeException("wrapper", new java.util.concurrent.TimeoutException())))
            .isEqualTo("Timed out");
        assertThat(McpToolDiscovery.describe(new RuntimeException("Client failed", new IllegalStateException("HTTP 404"))))
            .isEqualTo("HTTP 404");
        assertThat(McpToolDiscovery.describe(new IllegalStateException())).isEqualTo("IllegalStateException");
    }

    @Test
    void withNoServersConfigured_thereIsNothingToList() {
        assertThat(new McpToolDiscovery(List.of(), JSON, null, Duration.ofSeconds(15)).status()).isEmpty();
    }

    // --- helpers ---

    private static McpSyncClient client(String connection, Supplier<McpSchema.ListToolsResult> listTools) {
        McpSyncClient client = mock(McpSyncClient.class);
        when(client.getClientInfo()).thenReturn(new McpSchema.Implementation("incident-response-api - " + connection, "1.0.0"));
        when(client.listTools()).thenAnswer(call -> listTools.get());
        return client;
    }

    private static McpSchema.ListToolsResult tools(String... names) {
        return new McpSchema.ListToolsResult(
            Arrays.stream(names).map(name -> McpSchema.Tool.builder().name(name).build()).toList(), null);
    }

    private static McpToolDiscovery discoveryOf(McpSyncClient... clients) {
        return new McpToolDiscovery(List.of(clients), JSON, null, Duration.ofSeconds(15));
    }
}
