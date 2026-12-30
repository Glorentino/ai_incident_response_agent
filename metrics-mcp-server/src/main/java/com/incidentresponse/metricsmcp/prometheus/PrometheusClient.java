package com.incidentresponse.metricsmcp.prometheus;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import tools.jackson.databind.json.JsonMapper;

/** Sends PromQL to Prometheus's HTTP API. Knows nothing about tools; it only runs queries. */
@Component
public class PrometheusClient {

    /** One result of a query: its labels (such as uri or status) and its number. */
    public record Sample(Map<String, String> labels, double value) {
    }

    private final RestClient restClient;

    public PrometheusClient(RestClient.Builder builder, PrometheusProperties properties, JsonMapper jsonMapper) {
        this.restClient = builder
            .baseUrl(properties.url().toString())
            .defaultStatusHandler(status -> status.isError(), (request, response) -> {
                // Prometheus explains a bad query in its JSON "error" field: pass its words on
                String body = new String(response.getBody().readAllBytes());
                String reason;
                try {
                    reason = jsonMapper.readValue(body, PrometheusResponse.class).error();
                } catch (RuntimeException notJson) {
                    reason = body.strip();
                }
                throw new PrometheusException("Prometheus returned " + response.getStatusCode().value() + ": " + reason);
            })
            .build();
    }

    /**
     * Runs PromQL as of now. Results that aren't a real number are dropped: NaN comes from
     * dividing 0 by 0, which here means "no traffic", and the caller decides what that means.
     */
    public List<Sample> query(String promql) {
        PrometheusResponse response;
        try {
            response = restClient.get()
                // A template variable, so PromQL's {braces} are encoded as data instead of expanded
                .uri(uri -> uri.path("/api/v1/query").queryParam("query", "{query}").build(Map.of("query", promql)))
                .retrieve()
                .body(PrometheusResponse.class);
        } catch (ResourceAccessException ex) {
            throw new PrometheusException("Prometheus is unreachable: " + ex.getMessage());
        }
        if (response == null || !"success".equals(response.status())) {
            throw new PrometheusException("Prometheus returned an unexpected answer");
        }
        return response.data().result().stream()
            .map(result -> new Sample(result.metric(), Double.parseDouble(result.value().get(1))))
            .filter(sample -> Double.isFinite(sample.value()))
            .toList();
    }

    /** A query expected to give one number. Empty means there was nothing to measure. */
    public Optional<Double> queryScalar(String promql) {
        List<Sample> samples = query(promql);
        return samples.isEmpty() ? Optional.empty() : Optional.of(samples.get(0).value());
    }
}
