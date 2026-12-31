package com.incidentresponse.api.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.lessThan;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.execution.ToolExecutionException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.incidentresponse.api.TestcontainersConfiguration;
import com.incidentresponse.api.monitored_services.Environment;
import com.incidentresponse.api.monitored_services.MonitoredService;
import com.incidentresponse.api.monitored_services.MonitoredServiceRepository;
import com.incidentresponse.api.users.Role;
import com.incidentresponse.api.users.User;
import com.incidentresponse.api.users.UserRepository;
import com.jayway.jsonpath.JsonPath;

/**
 * Tool calls made for an investigation, over real MCP to fake servers, recorded in a real Postgres
 * and read back through the investigation API. The time limit is cut to 2 seconds so a slow tool
 * can be tested quickly.
 */
@SpringBootTest(properties = "spring.ai.mcp.client.request-timeout=2s")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class McpToolExecutionIntegrationTest {

    static final FakeMcpServer LOGS = FakeMcpServer.start("search_application_logs");
    static final FakeMcpServer METRICS = FakeMcpServer.start("get_error_rate");
    static final int GITHUB_PORT = FakeMcpServer.freePort();

    @DynamicPropertySource
    static void mcpServers(DynamicPropertyRegistry registry) {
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
    private UserRepository userRepository;

    @Autowired
    private MonitoredServiceRepository monitoredServiceRepository;

    private UUID investigationId;

    @BeforeEach
    void createInvestigation() throws Exception {
        // Random values, because the tests share one database and its unique constraints
        User user = userRepository.save(new User("Test", "User", "test-" + UUID.randomUUID() + "@example.com", Role.EMPLOYEE));
        MonitoredService service = monitoredServiceRepository.save(
            new MonitoredService("shop-" + UUID.randomUUID(), Environment.PRODUCTION));
        String incident = mockMvc.perform(post("/api/incidents")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    { "userId": "%s", "serviceId": "%s", "severity": "MAJOR", "title": "Checkout failing" }
                    """.formatted(user.getId(), service.getId())))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        String investigation = mockMvc.perform(post("/api/incidents/{id}/investigations", JsonPath.<String>read(incident, "$.id")))
            .andExpect(status().isAccepted()) // 202: the investigation is queued, not run yet
            .andReturn().getResponse().getContentAsString();
        investigationId = UUID.fromString(JsonPath.read(investigation, "$.id"));
    }

    @Test
    void everyCall_isRecordedInOrder_andShownOnTheInvestigation() throws Exception {
        callForInvestigation("search_application_logs", "{\"service\":\"shop\",\"level\":\"ERROR\"}");
        callForInvestigation("get_error_rate", "{\"service\":\"shop\"}");

        mockMvc.perform(get("/api/investigations/{id}", investigationId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.toolExecutions.length()").value(2))
            .andExpect(jsonPath("$.toolExecutions[0].server").value("logs"))
            .andExpect(jsonPath("$.toolExecutions[0].toolName").value("search_application_logs"))
            .andExpect(jsonPath("$.toolExecutions[0].input").value("{\"service\":\"shop\",\"level\":\"ERROR\"}"))
            .andExpect(jsonPath("$.toolExecutions[0].status").value("SUCCEEDED"))
            .andExpect(jsonPath("$.toolExecutions[0].result").value(org.hamcrest.Matchers.containsString("\"level\":\"ERROR\"")))
            .andExpect(jsonPath("$.toolExecutions[0].error").value(nullValue()))
            .andExpect(jsonPath("$.toolExecutions[0].durationMs").value(greaterThanOrEqualTo(0)))
            .andExpect(jsonPath("$.toolExecutions[1].server").value("metrics"))
            .andExpect(jsonPath("$.toolExecutions[1].toolName").value("get_error_rate"));
    }

    @Test
    void aToolsError_isRecordedAsFailed() throws Exception {
        assertThatThrownBy(() -> callForInvestigation("get_error_rate", "{\"service\":\"nope\"}"))
            .isInstanceOf(ToolExecutionException.class);

        mockMvc.perform(get("/api/investigations/{id}", investigationId))
            .andExpect(jsonPath("$.toolExecutions[0].status").value("FAILED"))
            .andExpect(jsonPath("$.toolExecutions[0].result").value(nullValue()))
            .andExpect(jsonPath("$.toolExecutions[0].error").value("Unknown service 'nope'. Available: shop"));
    }

    @Test
    void aToolThatTakesTooLong_isCutOff_andRecordedAsTimedOut() throws Exception {
        long startedAt = System.nanoTime();
        assertThatThrownBy(() -> callForInvestigation("search_application_logs", "{\"service\":\"shop\",\"sleepSeconds\":4}"))
            .isInstanceOf(ToolExecutionException.class)
            .hasMessage("The logs MCP server did not answer within 2 seconds.");
        long waitedMs = (System.nanoTime() - startedAt) / 1_000_000;
        assertThat(waitedMs).isBetween(1_900L, 3_900L); // cut off at the limit, not after the tool's 4 seconds

        mockMvc.perform(get("/api/investigations/{id}", investigationId))
            .andExpect(jsonPath("$.toolExecutions[0].status").value("TIMED_OUT"))
            .andExpect(jsonPath("$.toolExecutions[0].error").value("The logs MCP server did not answer within 2 seconds."))
            .andExpect(jsonPath("$.toolExecutions[0].durationMs").value(greaterThanOrEqualTo(1_900)))
            .andExpect(jsonPath("$.toolExecutions[0].durationMs").value(lessThan(3_900)));
    }

    /** Before step 4 this ended the investigation; now the model is told and can carry on without the server. */
    @Test
    void aServerThatStopsDuringAnInvestigation_isRecordedAsFailed() throws Exception {
        ToolCallback commits;
        try (FakeMcpServer github = FakeMcpServer.startOn(GITHUB_PORT, "get_recent_commits")) {
            commits = callback("get_recent_commits"); // found while the server is up...
        }
        // ...and called after it has gone
        assertThatThrownBy(() -> commits.call("{\"repository\":\"acme/shop\"}", investigationContext()))
            .isInstanceOf(ToolExecutionException.class)
            .hasMessage("The github MCP server could not be reached (Connection refused).");

        mockMvc.perform(get("/api/investigations/{id}", investigationId))
            .andExpect(jsonPath("$.toolExecutions[0].server").value("github"))
            .andExpect(jsonPath("$.toolExecutions[0].status").value("FAILED"))
            .andExpect(jsonPath("$.toolExecutions[0].error").value("The github MCP server could not be reached (Connection refused)."));
    }

    // --- helpers ---

    /** Calls a tool the way Spring AI does during an investigation: with the investigation's id in the tool context. */
    private String callForInvestigation(String tool, String arguments) {
        return callback(tool).call(arguments, investigationContext());
    }

    private ToolContext investigationContext() {
        return new ToolContext(Map.of(McpToolCallback.INVESTIGATION_ID, investigationId));
    }

    private ToolCallback callback(String name) {
        return discovery.toolCallbacks().stream()
            .filter(callback -> callback.getToolDefinition().name().equals(name))
            .findFirst()
            .orElseThrow(() -> new AssertionError("No tool " + name));
    }
}
