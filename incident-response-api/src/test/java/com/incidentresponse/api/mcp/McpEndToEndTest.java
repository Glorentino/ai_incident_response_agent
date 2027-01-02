package com.incidentresponse.api.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.incidentresponse.api.TestcontainersConfiguration;
import com.incidentresponse.api.monitored_services.Environment;
import com.incidentresponse.api.monitored_services.Integrations;
import com.incidentresponse.api.monitored_services.MonitoredService;
import com.incidentresponse.api.monitored_services.MonitoredServiceRepository;
import com.incidentresponse.api.users.Role;
import com.incidentresponse.api.users.User;
import com.incidentresponse.api.users.UserRepository;
import com.jayway.jsonpath.JsonPath;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The whole tool path against the real stack, without Claude: a faulty deployment in the shop,
 * then one tool on each real MCP server (Loki, Prometheus, GitHub behind them), called the way
 * Spring AI will call them, with arguments taken from the shop's stored integrations.
 *
 * <p>Needs the Compose stack running, so it is left out of the normal build. Run it with
 * {@code ./mvnw test -Pe2e}. The API under test is this one, with its own Testcontainers database;
 * the MCP servers, the shop and the observability stack are the ones in Compose.
 */
@Tag("e2e")
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class McpEndToEndTest {

    private static final String SHOP = "http://localhost:8081";
    private static final String SCENARIOS = "http://localhost:9081/actuator/scenarios";
    private static final Duration WAIT_FOR_SIGNALS = Duration.ofSeconds(120);

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private McpToolDiscovery discovery;

    @Autowired
    private JsonMapper json;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private MonitoredServiceRepository monitoredServiceRepository;

    @BeforeEach
    void startTheFaultyDeployment() throws Exception {
        assertThat(discovery.status())
            .as("all three MCP servers must be up: docker compose up -d")
            .allSatisfy(server -> assertThat(server.available()).as(server.server() + ": " + server.error()).isTrue());
        send(HttpRequest.newBuilder(URI.create(SCENARIOS)).DELETE());
        send(HttpRequest.newBuilder(URI.create(SCENARIOS + "/faulty-deployment")).POST(BodyPublishers.noBody()));
    }

    @AfterEach
    void resetTheShop() throws Exception {
        send(HttpRequest.newBuilder(URI.create(SCENARIOS)).DELETE());
    }

    @Test
    void anInvestigationOfTheShop_reachesLogsMetricsAndCode_andRecordsEveryCall() throws Exception {
        // The shop seeded by V8: everything below comes from its stored integrations, nothing is hard-coded
        MonitoredService shop = monitoredServiceRepository.findAll().stream()
            .filter(service -> service.getName().equals("shop") && service.getEnvironment() == Environment.PRODUCTION)
            .findFirst()
            .orElseThrow(() -> new AssertionError("V8 should have added the shop"));
        Integrations sources = shop.getIntegrations();
        UUID investigationId = startInvestigation(shop);
        Instant startedAt = Instant.now();

        // Logs and metrics take a few scrapes to show the failures, so wait for them while sending traffic
        String logArgs = json.writeValueAsString(Map.of(
            "service", sources.logService(), "level", "ERROR", "contains", "NullPointerException", "minutes", 15));
        String metricsArgs = json.writeValueAsString(Map.of("service", sources.metricsJob(), "minutes", 5));
        // Loki keeps the errors of an earlier run for 15 minutes, so only a newer one counts
        waitUntil("a new NullPointerException to reach Loki", "search_application_logs", logArgs,
            result -> result.path("totalMatches").asLong() > 0
                && Instant.parse(result.path("entries").get(0).path("time").asString()).isAfter(startedAt));
        waitUntil("the failures to reach Prometheus", "get_error_rate", metricsArgs,
            result -> result.path("failedRequests").asLong() > 0);

        // The recorded calls, one per server, as the model would make them
        JsonNode logs = callForInvestigation(investigationId, "search_application_logs", logArgs);
        JsonNode errorRate = callForInvestigation(investigationId, "get_error_rate", metricsArgs);
        JsonNode commits = callForInvestigation(investigationId, "get_recent_commits",
            json.writeValueAsString(Map.of("repository", sources.githubRepository(), "days", 90)));

        assertThat(logs.path("entries").get(0).toString()).contains("NullPointerException");
        assertThat(errorRate.path("errorPercent").asDouble()).isGreaterThan(0);
        assertThat(commits.path("commits").findValuesAsString("release")).contains("v1.4.1"); // the faulty release

        mockMvc.perform(get("/api/investigations/{id}", investigationId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.toolExecutions[*].server").value(contains("logs", "metrics", "github")))
            .andExpect(jsonPath("$.toolExecutions[*].status").value(everyItem(is("SUCCEEDED"))));
    }

    // --- helpers ---

    private UUID startInvestigation(MonitoredService shop) throws Exception {
        User user = userRepository.save(new User("E2E", "Test", "e2e-" + UUID.randomUUID() + "@example.com", Role.EMPLOYEE));
        String incident = mockMvc.perform(post("/api/incidents")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    { "userId": "%s", "serviceId": "%s", "severity": "MAJOR", "title": "Orders failing after a deployment" }
                    """.formatted(user.getId(), shop.getId())))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        String investigation = mockMvc.perform(post("/api/incidents/{id}/investigations", JsonPath.<String>read(incident, "$.id")))
            .andExpect(status().isAccepted())
            .andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(investigation, "$.id"));
    }

    /** Sends orders and asks the tool again, without recording, until the result shows what's expected. */
    private void waitUntil(String what, String tool, String arguments, Predicate<JsonNode> seen) throws Exception {
        Instant deadline = Instant.now().plus(WAIT_FOR_SIGNALS);
        while (Instant.now().isBefore(deadline)) {
            sendOrders();
            if (seen.test(json.readTree(callback(tool).call(arguments)))) {
                return;
            }
            Thread.sleep(5_000);
        }
        fail("Gave up after " + WAIT_FOR_SIGNALS.toSeconds() + " s waiting for " + what);
    }

    /** One order of each product; the monitor's discount is the one v1.4.1 broke. */
    private void sendOrders() throws Exception {
        for (String sku : new String[] {"KEYBOARD-01", "MOUSE-01", "MONITOR-01", "MONITOR-01"}) {
            send(HttpRequest.newBuilder(URI.create(SHOP + "/api/orders"))
                .header("Content-Type", "application/json")
                .POST(BodyPublishers.ofString("{\"sku\":\"" + sku + "\",\"quantity\":1}")));
        }
    }

    private JsonNode callForInvestigation(UUID investigationId, String tool, String arguments) {
        ToolContext context = new ToolContext(Map.of(McpToolCallback.INVESTIGATION_ID, investigationId));
        return json.readTree(callback(tool).call(arguments, context));
    }

    private ToolCallback callback(String name) {
        return discovery.toolCallbacks().stream()
            .filter(callback -> callback.getToolDefinition().name().equals(name))
            .findFirst()
            .orElseThrow(() -> new AssertionError("No tool " + name));
    }

    private void send(HttpRequest.Builder request) throws IOException, InterruptedException {
        try {
            http.send(request.timeout(Duration.ofSeconds(10)).build(), BodyHandlers.discarding());
        } catch (IOException ex) {
            throw new IOException("The shop isn't answering on " + request.build().uri() + ": docker compose up -d", ex);
        }
    }
}
