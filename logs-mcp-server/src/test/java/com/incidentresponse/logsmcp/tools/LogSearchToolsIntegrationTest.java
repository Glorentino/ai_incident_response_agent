package com.incidentresponse.logsmcp.tools;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import tools.jackson.databind.json.JsonMapper;

/**
 * Calls search_application_logs over MCP, the way the incident API will, against a real Loki
 * holding log lines this test wrote. Covers the query building (LogQL Loki actually accepts), the
 * result shape, and the validation the model can run into.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class LogSearchToolsIntegrationTest {

    @Container
    static final GenericContainer<?> LOKI = new GenericContainer<>("grafana/loki:3.6.24")
        .withCommand("-config.file=/etc/loki/local-config.yaml", "-ingester.min-ready-duration=0s")
        .withExposedPorts(3100)
        .waitingFor(Wait.forHttp("/ready").forStatusCode(200).withStartupTimeout(Duration.ofSeconds(60)));

    @DynamicPropertySource
    static void lokiUrl(DynamicPropertyRegistry registry) {
        registry.add("loki.url", () -> "http://" + LOKI.getHost() + ":" + LOKI.getMappedPort(3100));
    }

    @LocalServerPort
    int port;

    @Autowired
    JsonMapper jsonMapper;

    McpSyncClient client;

    /** Writes the log lines every test searches: a shop with one failed deployment, and a second service. */
    @BeforeAll
    static void writeLogs() throws Exception {
        Instant now = Instant.now();
        push("shop", List.of(
            line(now.minusSeconds(240), """
                {"message":"Order placed","logger_name":"com.shop.orders.OrderService","level":"INFO","thread_name":"exec-1"}"""),
            line(now.minusSeconds(180), """
                {"message":"Deployment completed","logger_name":"com.shop.platform.Release","level":"INFO","version":"1.4.1","previousVersion":"1.4.0"}"""),
            line(now.minusSeconds(120), """
                {"message":"Request failed","logger_name":"org.apache.catalina","level":"ERROR","stack_trace":"java.lang.NullPointerException: boom\\n\\tat com.shop.orders.DiscountCalculator.apply(DiscountCalculator.java:29)\\n\\tat f2\\n\\tat f3\\n\\tat f4\\n\\tat f5\\n\\tat f6\\n\\tat f7"}"""),
            line(now.minusSeconds(60), """
                {"message":"Request failed","logger_name":"org.apache.catalina","level":"ERROR"}"""),
            line(now.minusSeconds(30), """
                {"message":"Customer said \\"hello\\" twice","logger_name":"com.shop.Support","level":"WARN"}"""),
            line(now.minusSeconds(25), """
                {"message":"Report saved to C:\\\\reports\\\\daily","logger_name":"com.shop.Reports","level":"INFO"}"""),
            line(now.minusSeconds(20), "plain text, not JSON")));
        // A service the tools are not allowed to read
        push("payments-vault", List.of(line(now.minusSeconds(30), """
            {"message":"secret","level":"ERROR"}""")));
    }

    @BeforeEach
    void connect() {
        client = McpClient.sync(HttpClientStreamableHttpTransport.builder("http://localhost:" + port).endpoint("/mcp").build())
            .requestTimeout(Duration.ofSeconds(20))
            .build();
        client.initialize();
    }

    @AfterEach
    void disconnect() {
        client.closeGracefully();
    }

    @Test
    void listsTheToolAsReadOnly() {
        var tool = client.listTools().tools().stream()
            .filter(t -> t.name().equals("search_application_logs")).findFirst().orElseThrow();

        assertThat(tool.annotations().readOnlyHint()).isTrue();
        assertThat(tool.annotations().destructiveHint()).isFalse();
        assertThat(tool.inputSchema().get("required")).isEqualTo(List.of("service"));
    }

    @Test
    void errorSearch_returnsNewestFirstWithTrimmedStackTrace() {
        LogSearchResult result = search(Map.of("service", "shop", "level", "ERROR"));

        assertThat(result.totalMatches()).isEqualTo(2);
        assertThat(result.summary()).isEqualTo("2 matching lines in the last 15 minutes.");
        assertThat(result.entries()).extracting(LogEntry::level).containsOnly("ERROR");
        assertThat(result.entries().get(0).time()).isAfter(result.entries().get(1).time());

        List<String> stackTrace = result.entries().get(1).stackTrace();
        assertThat(stackTrace).hasSize(LogSearchTools.STACK_TRACE_LINES);
        assertThat(stackTrace.get(1)).isEqualTo("at com.shop.orders.DiscountCalculator.apply(DiscountCalculator.java:29)");
    }

    @Test
    void extraFieldsAreKept_andNoiseIsDropped() {
        LogSearchResult result = search(Map.of("service", "shop", "contains", "Deployment completed"));

        LogEntry deployment = result.entries().get(0);
        assertThat(deployment.fields()).containsEntry("version", "1.4.1").containsEntry("previousVersion", "1.4.0");
        assertThat(deployment.fields()).doesNotContainKeys("thread_name", "level", "message");
    }

    @Test
    void limit_capsTheLines_butTheTotalCountsEverything() {
        LogSearchResult result = search(Map.of("service", "shop", "limit", 2));

        assertThat(result.entries()).hasSize(2);
        assertThat(result.totalMatches()).isEqualTo(7);
        assertThat(result.summary()).isEqualTo("7 matching lines in the last 15 minutes; showing the newest 2.");
    }

    @Test
    void lineThatIsNotJson_isKeptAsPlainText() {
        LogSearchResult result = search(Map.of("service", "shop", "contains", "plain text"));

        assertThat(result.entries()).singleElement().satisfies(entry -> {
            assertThat(entry.message()).isEqualTo("plain text, not JSON");
            assertThat(entry.level()).isNull();
        });
    }

    @Test
    void noMatches_isZero_notMissing() {
        LogSearchResult result = search(Map.of("service", "shop", "contains", "OutOfMemoryError"));

        assertThat(result.totalMatches()).isZero();
        assertThat(result.entries()).isEmpty();
        assertThat(result.summary()).isEqualTo("No matching log lines in the last 15 minutes.");
    }

    /** The line is stored as JSON, where the quotes are escaped: the search must still find it. */
    @Test
    void quotesInSearchText_areSearchedForLiterally() {
        LogSearchResult result = search(Map.of("service", "shop", "contains", "said \"hello\""));

        assertThat(result.entries()).singleElement()
            .extracting(LogEntry::message).isEqualTo("Customer said \"hello\" twice");
    }

    @Test
    void backslashesInSearchText_areSearchedForLiterally() {
        LogSearchResult result = search(Map.of("service", "shop", "contains", "C:\\reports\\daily"));

        assertThat(result.entries()).singleElement()
            .extracting(LogEntry::message).isEqualTo("Report saved to C:\\reports\\daily");
    }

    /** Without escaping, this would close the string and add a selector matching every service. */
    @Test
    void injectionAttempt_cannotReachOtherServices() {
        LogSearchResult result = search(Map.of("service", "shop", "contains", "x\"} or {service=~\".+"));

        assertThat(result.totalMatches()).isZero();
    }

    @Test
    void serviceOutsideTheAllowList_isRefused() {
        String error = searchExpectingError(Map.of("service", "payments-vault"));

        assertThat(error).contains("Unknown service 'payments-vault'. Available: shop");
    }

    @Test
    void outOfRangeNumbers_areRefusedWithTheAllowedRange() {
        assertThat(searchExpectingError(Map.of("service", "shop", "minutes", 61)))
            .contains("'minutes' must be between 1 and 60, got 61");
        assertThat(searchExpectingError(Map.of("service", "shop", "limit", 0)))
            .contains("'limit' must be between 1 and 50, got 0");
    }

    @Test
    void unknownLevel_isRefusedByTheSchema() {
        assertThat(searchExpectingError(Map.of("service", "shop", "level", "FATAL")))
            .contains("does not have a value in the enumeration");
    }

    @Test
    void longOrMultiLineSearchText_isRefused() {
        assertThat(searchExpectingError(Map.of("service", "shop", "contains", "x".repeat(201))))
            .contains("limited to 200 characters");
        assertThat(searchExpectingError(Map.of("service", "shop", "contains", "a\nb")))
            .contains("can't include line breaks");
    }

    // --- helpers ---

    private LogSearchResult search(Map<String, Object> arguments) {
        CallToolResult result = call(arguments);
        assertThat(result.isError()).as(text(result)).isFalse();
        return jsonMapper.readValue(text(result), LogSearchResult.class);
    }

    private String searchExpectingError(Map<String, Object> arguments) {
        CallToolResult result = call(arguments);
        assertThat(result.isError()).as(text(result)).isTrue();
        return text(result);
    }

    private CallToolResult call(Map<String, Object> arguments) {
        return client.callTool(new CallToolRequest("search_application_logs", new HashMap<>(arguments)));
    }

    private static String text(CallToolResult result) {
        return ((TextContent) result.content().get(0)).text();
    }

    private static List<String> line(Instant time, String text) {
        long nanos = time.getEpochSecond() * 1_000_000_000L + time.getNano();
        return List.of(Long.toString(nanos), text.strip());
    }

    /** Sends lines to Loki's push API, labelled with the service, as Alloy does for the real shop. */
    private static void push(String service, List<List<String>> values) throws Exception {
        String body = JsonMapper.builder().build().writeValueAsString(Map.of(
            "streams", List.of(Map.of("stream", Map.of("service", service), "values", new ArrayList<>(values)))));
        HttpResponse<String> response = HttpClient.newHttpClient().send(
            HttpRequest.newBuilder(URI.create("http://" + LOKI.getHost() + ":" + LOKI.getMappedPort(3100) + "/loki/api/v1/push"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build(),
            HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(204);
    }
}
