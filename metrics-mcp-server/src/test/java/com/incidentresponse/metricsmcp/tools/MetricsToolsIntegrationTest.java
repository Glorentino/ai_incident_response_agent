package com.incidentresponse.metricsmcp.tools;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.Testcontainers;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.junit.jupiter.Container;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import tools.jackson.databind.json.JsonMapper;

/**
 * Calls the metric tools over MCP, the way the incident API will, against a real Prometheus. It
 * scrapes FakeShopMetrics every second, so every PromQL query the tools build really runs, on
 * data whose proportions the test knows.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@org.testcontainers.junit.jupiter.Testcontainers
class MetricsToolsIntegrationTest {

    static final FakeShopMetrics FAKE_SHOP = startFakeShop();

    @Container
    static final GenericContainer<?> PROMETHEUS = new GenericContainer<>("prom/prometheus:v3.17.0")
        .withCopyToContainer(Transferable.of("""
            global:
              scrape_interval: 1s
            scrape_configs:
              - job_name: shop
                metrics_path: /metrics
                static_configs:
                  - targets: ["host.testcontainers.internal:%1$d"]
              - job_name: quiet
                metrics_path: /quiet
                static_configs:
                  - targets: ["host.testcontainers.internal:%1$d"]
            """.formatted(FAKE_SHOP.port())), "/etc/prometheus/prometheus.yml")
        .withExposedPorts(9090)
        .waitingFor(Wait.forHttp("/-/ready").forStatusCode(200));

    @DynamicPropertySource
    static void prometheus(DynamicPropertyRegistry registry) {
        registry.add("prometheus.url", MetricsToolsIntegrationTest::prometheusUrl);
        registry.add("prometheus.allowed-services", () -> "shop,quiet");
    }

    @LocalServerPort
    int port;

    @Autowired
    JsonMapper jsonMapper;

    McpSyncClient client;

    /** The fake shop must exist, and be reachable from inside Docker, before Prometheus starts. */
    private static FakeShopMetrics startFakeShop() {
        try {
            FakeShopMetrics fake = new FakeShopMetrics();
            Testcontainers.exposeHostPorts(fake.port());
            return fake;
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** rate() and increase() need several samples in the window: wait for 5 scrapes of each job. */
    @BeforeAll
    static void waitForScrapes() throws Exception {
        String query = URLEncoder.encode("min(count_over_time(up[1m])) >= 5 and min(up) == 1", StandardCharsets.UTF_8);
        HttpClient http = HttpClient.newHttpClient();
        long deadline = System.nanoTime() + Duration.ofSeconds(60).toNanos();
        while (System.nanoTime() < deadline) {
            String body = http.send(HttpRequest.newBuilder(URI.create(prometheusUrl() + "/api/v1/query?query=" + query)).build(),
                HttpResponse.BodyHandlers.ofString()).body();
            if (!body.contains("\"result\":[]")) {
                return;
            }
            Thread.sleep(500);
        }
        throw new IllegalStateException("Prometheus didn't scrape the fake shop within 60 seconds");
    }

    @AfterAll
    static void stopFakeShop() {
        FAKE_SHOP.close();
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
    void listsThreeReadOnlyTools() {
        assertThat(client.listTools().tools()).extracting(tool -> tool.name())
            .containsExactlyInAnyOrder("get_error_rate", "get_response_latency", "get_database_connections");
        assertThat(client.listTools().tools()).allSatisfy(tool -> {
            assertThat(tool.annotations().readOnlyHint()).isTrue();
            assertThat(tool.annotations().destructiveHint()).isFalse();
        });
    }

    // --- get_error_rate ---

    /** 1 in 8 customer requests fail. If /actuator traffic were counted, it would look like about 2%. */
    @Test
    void errorRate_countsOnlyCustomerTraffic_andGroupsTheFailures() {
        ErrorRateResult result = call("get_error_rate", Map.of("service", "shop", "minutes", 1), ErrorRateResult.class);

        assertThat(result.totalRequests()).isPositive();
        assertThat(result.errorPercent()).isCloseTo(12.5, within(1.0));
        assertThat(result.failures()).singleElement().satisfies(group -> {
            assertThat(group.method()).isEqualTo("POST");
            assertThat(group.uri()).isEqualTo("/api/orders");
            assertThat(group.status()).isEqualTo("503");
        });
        assertThat(result.summary()).contains("% of requests failed").contains("in the last minute.");
    }

    @Test
    void errorRate_withNoTraffic_isNull_notZero() {
        ErrorRateResult result = call("get_error_rate", Map.of("service", "quiet", "minutes", 1), ErrorRateResult.class);

        assertThat(result.errorPercent()).isNull();
        assertThat(result.totalRequests()).isZero();
        assertThat(result.summary()).isEqualTo("No traffic in the last minute, so there is no error rate to measure.");
    }

    // --- get_response_latency ---

    /** Orders: 3 at 20 ms and 1 at 3 s, so 765 ms on average. Inventory: 5 ms. */
    @Test
    void latency_listsSlowestFirst_withAverageAndPeak() {
        LatencyResult result = call("get_response_latency", Map.of("service", "shop", "minutes", 1), LatencyResult.class);

        assertThat(result.endpoints()).extracting(EndpointLatency::uri)
            .containsExactly("/api/orders", "/api/inventory/{sku}");
        EndpointLatency orders = result.endpoints().get(0);
        assertThat(orders.averageMs()).isCloseTo(765.0, within(5.0));
        assertThat(orders.recentPeakMs()).isEqualTo(3000.0);
        assertThat(result.endpoints().get(1).averageMs()).isCloseTo(5.0, within(0.5));
    }

    /** Prometheus has only existed for seconds, so there is no hour before to compare with. */
    @Test
    void latency_withoutEarlierTraffic_hasNoBaseline() {
        LatencyResult result = call("get_response_latency", Map.of("service", "shop", "minutes", 1), LatencyResult.class);

        assertThat(result.endpoints()).allSatisfy(endpoint -> assertThat(endpoint.baselineAverageMs()).isNull());
        assertThat(result.summary()).endsWith("(no earlier traffic to compare with).");
    }

    @Test
    void latency_withNoTraffic_listsNothing() {
        LatencyResult result = call("get_response_latency", Map.of("service", "quiet", "minutes", 1), LatencyResult.class);

        assertThat(result.endpoints()).isEmpty();
        assertThat(result.summary()).isEqualTo("No traffic in the last minute, so there is no latency to measure.");
    }

    // --- get_database_connections ---

    @Test
    void connections_withTimeouts_areReportedAsExhausted() {
        DatabaseConnectionsResult result = call("get_database_connections", Map.of("service", "shop", "minutes", 1),
            DatabaseConnectionsResult.class);

        PoolStatus pool = result.pools().get(0);
        assertThat(pool.pool()).isEqualTo("HikariPool-1");
        assertThat(pool.max()).isEqualTo(10);
        assertThat(pool.peakActive()).isEqualTo(10);
        assertThat(pool.pending()).isEqualTo(6);
        assertThat(pool.timeouts()).isPositive();
        assertThat(pool.averageWaitMs()).isCloseTo(2000.0, within(1.0));
        assertThat(result.summary()).startsWith("HikariPool-1 exhausted: ");
    }

    @Test
    void connections_withoutTimeouts_areHealthy_andWaitIsUnknown() {
        DatabaseConnectionsResult result = call("get_database_connections", Map.of("service", "quiet", "minutes", 1),
            DatabaseConnectionsResult.class);

        assertThat(result.pools().get(0).timeouts()).isZero();
        assertThat(result.pools().get(0).averageWaitMs()).isNull();
        assertThat(result.summary()).isEqualTo("HikariPool-1 healthy: peak 0 of 10 connections in use, no timeouts.");
    }

    // --- validation, the same for all three tools ---

    @Test
    void serviceOutsideTheAllowList_isRefused_byEveryTool() {
        for (String tool : List.of("get_error_rate", "get_response_latency", "get_database_connections")) {
            assertThat(callExpectingError(tool, Map.of("service", "prometheus")))
                .contains("Unknown service 'prometheus'. Available: shop, quiet");
        }
    }

    @Test
    void outOfRangeMinutes_isRefused() {
        assertThat(callExpectingError("get_error_rate", Map.of("service", "shop", "minutes", 61)))
            .contains("'minutes' must be between 1 and 60, got 61");
    }

    @Test
    void missingService_isRefusedByTheSchema() {
        assertThat(callExpectingError("get_database_connections", Map.of()))
            .contains("required property 'service' not found");
    }

    // --- helpers ---

    private <T> T call(String tool, Map<String, Object> arguments, Class<T> type) {
        CallToolResult result = client.callTool(new CallToolRequest(tool, new HashMap<>(arguments)));
        assertThat(result.isError()).as(text(result)).isFalse();
        return jsonMapper.readValue(text(result), type);
    }

    private String callExpectingError(String tool, Map<String, Object> arguments) {
        CallToolResult result = client.callTool(new CallToolRequest(tool, new HashMap<>(arguments)));
        assertThat(result.isError()).as(text(result)).isTrue();
        return text(result);
    }

    private static String text(CallToolResult result) {
        return ((TextContent) result.content().get(0)).text();
    }

    private static String prometheusUrl() {
        return "http://" + PROMETHEUS.getHost() + ":" + PROMETHEUS.getMappedPort(9090);
    }
}
