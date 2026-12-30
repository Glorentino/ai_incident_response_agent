package com.incidentresponse.metricsmcp.prometheus;

import java.util.List;
import java.util.Map;

/**
 * The parts of Prometheus's JSON answer we use. An instant query returns a "vector": one result
 * per label combination, each with value [timestamp, "number"].
 */
public record PrometheusResponse(String status, String error, Data data) {

    public record Data(String resultType, List<Result> result) {
    }

    public record Result(Map<String, String> metric, List<String> value) {
    }
}
