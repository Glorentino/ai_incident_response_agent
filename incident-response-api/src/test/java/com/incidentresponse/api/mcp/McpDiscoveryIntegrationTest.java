package com.incidentresponse.api.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.AfterAll;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.execution.ToolExecutionException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.incidentresponse.api.TestcontainersConfiguration;

import tools.jackson.databind.json.JsonMapper;

/**
 * Starts the whole API with its real MCP clients and the real configuration from application.yaml,
 * pointed at fake MCP servers. The github server is down when the API starts, which used to stop
 * the API from starting at all. Tools are called the way Spring AI calls them when the model asks.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class McpDiscoveryIntegrationTest {

    static final FakeMcpServer LOGS = FakeMcpServer.start("search_application_logs");
    static final FakeMcpServer METRICS = FakeMcpServer.start("get_error_rate", "get_database_connections");
    static final int GITHUB_PORT = FakeMcpServer.freePort();

    @DynamicPropertySource
    static void mcpServers(DynamicPropertyRegistry registry) {
        // The same variables Docker Compose sets
        registry.add("MCP_LOGS_URL", LOGS::url);
        registry.add("MCP_METRICS_URL", METRICS::url);
        registry.add("MCP_GITHUB_URL", () -> "http://localhost:" + GITHUB_PORT);
    }

    @AfterAll
    static void stopServers() {
        LOGS.close();
        METRICS.close();
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private McpToolDiscovery discovery;

    @Autowired
    private JsonMapper jsonMapper;

    @Test
    void listsTheToolsOfEveryReachableServer_overMcp() throws Exception {
        mockMvc.perform(get("/api/mcp/servers"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.server == 'logs')].available").value(contains(true)))
            .andExpect(jsonPath("$[?(@.server == 'logs')].tools[*]").value(contains("search_application_logs")))
            .andExpect(jsonPath("$[?(@.server == 'metrics')].tools[*]")
                .value(contains("get_database_connections", "get_error_rate"))); // sorted by name
    }

    /** Also proves the API started at all: before initialized: false, a server that was down made startup fail. */
    @Test
    void aServerThatIsDown_isReported_andPickedUpOnceItAnswers() throws Exception {
        mockMvc.perform(get("/api/mcp/servers"))
            .andExpect(jsonPath("$[?(@.server == 'github')].available").value(contains(false)))
            .andExpect(jsonPath("$[?(@.server == 'github')].error").value(contains("Connection refused")));

        try (FakeMcpServer github = FakeMcpServer.startOn(GITHUB_PORT, "get_recent_commits", "get_commit_details")) {
            mockMvc.perform(get("/api/mcp/servers"))
                .andExpect(jsonPath("$[?(@.server == 'github')].available").value(contains(true)))
                .andExpect(jsonPath("$[?(@.server == 'github')].tools[*]")
                    .value(contains("get_commit_details", "get_recent_commits")));
        }
    }

    // --- the tools as Spring AI gets them ---

    @Test
    void toolCallbacks_runTheToolOverMcp_withTheModelsArguments() {
        ToolCallback search = callback("search_application_logs");

        String result = search.call("{\"service\":\"shop\",\"level\":\"ERROR\",\"minutes\":15}");

        // Compared as JSON, where the order of keys doesn't matter
        assertThat(jsonMapper.readTree(result)).isEqualTo(jsonMapper.readTree("""
            {"tool": "search_application_logs", "arguments": {"service": "shop", "level": "ERROR", "minutes": 15}}
            """));
    }

    @Test
    void toolCallbacks_handAToolsErrorBack_asSpringAiExpects() {
        ToolCallback errorRate = callback("get_error_rate");

        assertThatThrownBy(() -> errorRate.call("{\"service\":\"nope\"}"))
            .isInstanceOf(ToolExecutionException.class)
            .hasMessage("Unknown service 'nope'. Available: shop");
    }

    private ToolCallback callback(String name) {
        return discovery.toolCallbacks().stream()
            .filter(callback -> callback.getToolDefinition().name().equals(name))
            .findFirst()
            .orElseThrow();
    }
}
