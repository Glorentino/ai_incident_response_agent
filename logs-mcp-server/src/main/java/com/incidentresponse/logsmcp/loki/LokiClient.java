package com.incidentresponse.logsmcp.loki;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

/** Sends LogQL to Loki's HTTP API. Knows nothing about tools; it only runs queries. */
@Component
public class LokiClient {

    /** One log line as Loki stores it: when it arrived, and the raw text. */
    public record LogLine(Instant time, String line) {
    }

    private final RestClient restClient;

    public LokiClient(RestClient.Builder builder, LokiProperties properties) {
        this.restClient = builder
            .baseUrl(properties.url().toString())
            .defaultStatusHandler(status -> status.isError(), (request, response) -> {
                // Loki explains a bad query in plain text, not JSON: pass its words on
                String body = new String(response.getBody().readAllBytes()).strip();
                throw new LokiException("Loki returned " + response.getStatusCode().value() + ": " + body);
            })
            .build();
    }

    /** The newest matching lines in [start, end], newest first. */
    public List<LogLine> queryLines(String logql, Instant start, Instant end, int limit) {
        LokiResponse response = get("/loki/api/v1/query_range", Map.of(
            "query", logql,
            "start", toNanos(start),
            "end", toNanos(end),
            "limit", limit,
            "direction", "backward"));

        List<LogLine> lines = new ArrayList<>();
        for (LokiResponse.Result stream : response.data().result()) {
            for (List<String> value : stream.values()) {
                lines.add(new LogLine(fromNanos(value.get(0)), value.get(1)));
            }
        }
        // Each stream is sorted on its own; merge them so the newest line comes first overall
        lines.sort(Comparator.comparing(LogLine::time).reversed());
        return lines.size() > limit ? lines.subList(0, limit) : lines;
    }

    /**
     * Runs a query that produces one number, such as sum(count_over_time(...)), as of now.
     * No result means nothing matched, so that is 0, never "unknown".
     */
    public long queryCount(String logql) {
        LokiResponse response = get("/loki/api/v1/query", Map.of("query", logql));
        return response.data().result().stream()
            .mapToLong(result -> (long) Double.parseDouble(result.value().get(1)))
            .sum();
    }

    /**
     * Each parameter goes in as a URI template variable ("query={query}"), so its value is encoded
     * as data. Put in directly, LogQL's own braces, as in {service="shop"}, would be read as
     * template variables.
     */
    private LokiResponse get(String path, Map<String, Object> params) {
        try {
            LokiResponse response = restClient.get()
                .uri(uri -> {
                    uri.path(path);
                    params.keySet().forEach(name -> uri.queryParam(name, "{" + name + "}"));
                    return uri.build(params);
                })
                .retrieve()
                .body(LokiResponse.class);
            if (response == null || !"success".equals(response.status())) {
                throw new LokiException("Loki returned an unexpected answer");
            }
            return response;
        } catch (ResourceAccessException ex) {
            throw new LokiException("Loki is unreachable: " + ex.getMessage());
        }
    }

    private static String toNanos(Instant instant) {
        return instant.getEpochSecond() + String.format("%09d", instant.getNano());
    }

    private static Instant fromNanos(String nanos) {
        long value = Long.parseLong(nanos);
        return Instant.ofEpochSecond(value / 1_000_000_000L, value % 1_000_000_000L);
    }
}
