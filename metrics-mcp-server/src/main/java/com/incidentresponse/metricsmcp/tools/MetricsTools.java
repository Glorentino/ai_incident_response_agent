package com.incidentresponse.metricsmcp.tools;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

import com.incidentresponse.metricsmcp.prometheus.PrometheusClient;
import com.incidentresponse.metricsmcp.prometheus.PrometheusClient.Sample;
import com.incidentresponse.metricsmcp.prometheus.PrometheusProperties;

/**
 * Read-only metric tools. Every PromQL query is built here from validated inputs: the model never
 * writes PromQL itself, so it can't query other jobs or send an expensive query.
 */
@Component
public class MetricsTools {

    static final int DEFAULT_MINUTES = 5;
    static final int MAX_MINUTES = 60;
    static final int MAX_FAILURE_GROUPS = 10;

    /** Spring's per-request timer. Requests to /actuator are monitoring, not customers, so they're left out. */
    private static final String REQUESTS = "http_server_requests_seconds";
    private static final String CUSTOMER_TRAFFIC = "uri!~\"/actuator.*\"";

    private final PrometheusClient prometheus;
    private final PrometheusProperties properties;

    public MetricsTools(PrometheusClient prometheus, PrometheusProperties properties) {
        this.prometheus = prometheus;
        this.properties = properties;
    }

    @McpTool(
        name = "get_error_rate",
        description = """
            Shows how many of a service's HTTP requests failed with a server error (5xx) over the last \
            few minutes, and groups the failures by endpoint, status and exception. errorPercent is \
            null when there was no traffic at all, which is different from 0%.""",
        annotations = @McpTool.McpAnnotations(
            readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public ErrorRateResult getErrorRate(
        @McpToolParam(description = "Service to check, for example 'shop'") String service,
        @McpToolParam(description = "How many minutes back to look: 1 to 60. Default 5", required = false) Integer minutes) {

        int window = window(minutes);
        String all = selector(service, CUSTOMER_TRAFFIC);
        String failed = selector(service, CUSTOMER_TRAFFIC, "status=~\"5..\"");

        long total = count("sum(increase(" + REQUESTS + "_count" + all + "[" + window + "m]))");
        long failedCount = count("sum(increase(" + REQUESTS + "_count" + failed + "[" + window + "m]))");
        List<FailureGroup> failures = prometheus.query(
                "sum by (method, uri, status, exception) (increase(" + REQUESTS + "_count" + failed + "[" + window + "m]))")
            .stream()
            .map(s -> new FailureGroup(s.labels().get("method"), s.labels().get("uri"),
                s.labels().get("status"), s.labels().get("exception"), Math.round(s.value())))
            .filter(group -> group.count() > 0)
            .sorted(Comparator.comparingLong(FailureGroup::count).reversed())
            .limit(MAX_FAILURE_GROUPS)
            .toList();

        if (total == 0) {
            return new ErrorRateResult(service, window, 0, 0, null, List.of(),
                "No traffic in the last " + minutesText(window) + ", so there is no error rate to measure.");
        }
        double percent = round(100.0 * failedCount / total);
        String summary = failedCount == 0
            ? "No failed requests: 0 of " + total + " in the last " + minutesText(window) + "."
            : percent + "% of requests failed (" + failedCount + " of " + total + ") in the last " + minutesText(window) + ".";
        return new ErrorRateResult(service, window, total, failedCount, percent, failures, summary);
    }

    @McpTool(
        name = "get_response_latency",
        description = """
            Shows how long a service's endpoints take to respond: the average over the last few \
            minutes, the average in the hour before that (to compare against what is normal), and \
            the recent slowest request. Endpoints are listed slowest first.""",
        annotations = @McpTool.McpAnnotations(
            readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public LatencyResult getResponseLatency(
        @McpToolParam(description = "Service to check, for example 'shop'") String service,
        @McpToolParam(description = "How many minutes back to look: 1 to 60. Default 5", required = false) Integer minutes) {

        int window = window(minutes);
        String sel = selector(service, CUSTOMER_TRAFFIC);
        String range = "[" + window + "m]";
        String baselineRange = "[1h] offset " + window + "m";

        Map<String, Double> requests = byEndpoint("sum by (method, uri) (increase(" + REQUESTS + "_count" + sel + range + "))");
        Map<String, Double> average = byEndpoint(averageQuery(sel, range));
        Map<String, Double> baseline = byEndpoint(averageQuery(sel, baselineRange));
        Map<String, Double> peak = byEndpoint("max by (method, uri) (max_over_time(" + REQUESTS + "_max" + sel + range + "))");

        List<EndpointLatency> endpoints = new ArrayList<>();
        average.forEach((key, avgSeconds) -> {
            long count = Math.round(requests.getOrDefault(key, 0.0));
            if (count == 0) {
                return;
            }
            String[] methodAndUri = key.split(" ", 2);
            endpoints.add(new EndpointLatency(methodAndUri[0], methodAndUri[1], count, millis(avgSeconds),
                baseline.containsKey(key) ? millis(baseline.get(key)) : null,
                peak.containsKey(key) ? millis(peak.get(key)) : null));
        });
        endpoints.sort(Comparator.comparingDouble(EndpointLatency::averageMs).reversed());

        String summary;
        if (endpoints.isEmpty()) {
            summary = "No traffic in the last " + minutesText(window) + ", so there is no latency to measure.";
        } else {
            EndpointLatency slowest = endpoints.get(0);
            summary = "Slowest endpoint: " + slowest.method() + " " + slowest.uri() + " averaging "
                + slowest.averageMs() + " ms over the last " + minutesText(window)
                + (slowest.baselineAverageMs() == null ? " (no earlier traffic to compare with)."
                    : " (" + slowest.baselineAverageMs() + " ms in the hour before).");
        }
        return new LatencyResult(service, window, endpoints, summary);
    }

    @McpTool(
        name = "get_database_connections",
        description = """
            Shows a service's database connection pool: connections in use, free and waiting now, the \
            peak in use over the last few minutes, and how many requests timed out waiting for a \
            connection. Timeouts, not high usage on its own, show that the pool has run out.""",
        annotations = @McpTool.McpAnnotations(
            readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public DatabaseConnectionsResult getDatabaseConnections(
        @McpToolParam(description = "Service to check, for example 'shop'") String service,
        @McpToolParam(description = "How many minutes back to look: 1 to 60. Default 5", required = false) Integer minutes) {

        int window = window(minutes);
        String sel = selector(service);
        String range = "[" + window + "m]";

        Map<String, Double> max = byPool("hikaricp_connections_max" + sel);
        Map<String, Double> active = byPool("hikaricp_connections_active" + sel);
        Map<String, Double> idle = byPool("hikaricp_connections_idle" + sel);
        Map<String, Double> pending = byPool("hikaricp_connections_pending" + sel);
        Map<String, Double> peak = byPool("max_over_time(hikaricp_connections_active" + sel + range + ")");
        Map<String, Double> timeouts = byPool("increase(hikaricp_connections_timeout_total" + sel + range + ")");
        Map<String, Double> waitSeconds = byPool("rate(hikaricp_connections_acquire_seconds_sum" + sel + range + ")"
            + " / rate(hikaricp_connections_acquire_seconds_count" + sel + range + ")");

        List<PoolStatus> pools = max.keySet().stream().sorted()
            .map(pool -> new PoolStatus(pool,
                whole(max.get(pool)), whole(active.get(pool)), whole(idle.get(pool)), whole(pending.get(pool)),
                whole(peak.get(pool)), Math.round(timeouts.getOrDefault(pool, 0.0)),
                waitSeconds.containsKey(pool) ? millis(waitSeconds.get(pool)) : null))
            .toList();

        return new DatabaseConnectionsResult(service, window, pools, summarizePools(pools, window));
    }

    private static String summarizePools(List<PoolStatus> pools, int window) {
        if (pools.isEmpty()) {
            return "No connection pool metrics found for this service.";
        }
        List<String> lines = new ArrayList<>();
        for (PoolStatus pool : pools) {
            String usage = "peak " + pool.peakActive() + " of " + pool.max() + " connections in use";
            if (pool.timeouts() > 0) {
                lines.add(pool.pool() + " exhausted: " + pool.timeouts() + " requests timed out waiting for a connection in the last "
                    + minutesText(window) + " (" + usage + ").");
            } else if (pool.peakActive() >= pool.max()) {
                lines.add(pool.pool() + " busy but coping: " + usage + ", and no request timed out waiting.");
            } else {
                lines.add(pool.pool() + " healthy: " + usage + ", no timeouts.");
            }
        }
        return String.join(" ", lines);
    }

    // --- validation ---

    /** The PromQL label selector for a service, checked against the allow-list first. */
    private String selector(String service, String... extra) {
        if (!properties.allowedServices().contains(service)) {
            throw new IllegalArgumentException(
                "Unknown service '" + service + "'. Available: " + String.join(", ", properties.allowedServices()));
        }
        StringBuilder sel = new StringBuilder("{job=\"").append(service).append('"');
        for (String matcher : extra) {
            sel.append(", ").append(matcher);
        }
        return sel.append('}').toString();
    }

    private static int window(Integer minutes) {
        if (minutes == null) {
            return DEFAULT_MINUTES;
        }
        if (minutes < 1 || minutes > MAX_MINUTES) {
            throw new IllegalArgumentException("'minutes' must be between 1 and " + MAX_MINUTES + ", got " + minutes);
        }
        return minutes;
    }

    // --- queries ---

    private static String averageQuery(String sel, String range) {
        return "sum by (method, uri) (rate(" + REQUESTS + "_sum" + sel + range + "))"
            + " / sum by (method, uri) (rate(" + REQUESTS + "_count" + sel + range + "))";
    }

    /** A sum that is 0 when Prometheus has no series for it, never "missing". */
    private long count(String promql) {
        return Math.round(prometheus.queryScalar(promql).orElse(0.0));
    }

    private Map<String, Double> byEndpoint(String promql) {
        Map<String, Double> values = new HashMap<>();
        for (Sample sample : prometheus.query(promql)) {
            values.put(sample.labels().get("method") + " " + sample.labels().get("uri"), sample.value());
        }
        return values;
    }

    private Map<String, Double> byPool(String promql) {
        Map<String, Double> values = new HashMap<>();
        for (Sample sample : prometheus.query(promql)) {
            values.put(sample.labels().get("pool"), sample.value());
        }
        return values;
    }

    private static String minutesText(int minutes) {
        return minutes == 1 ? "minute" : minutes + " minutes";
    }

    private static double millis(double seconds) {
        return round(seconds * 1000);
    }

    private static double round(double value) {
        return Math.round(value * 10) / 10.0;
    }

    private static int whole(Double value) {
        return value == null ? 0 : (int) Math.round(value);
    }
}
