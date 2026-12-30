package com.incidentresponse.logsmcp.loki;

import java.util.List;
import java.util.Map;

/**
 * The parts of Loki's JSON answer we use. A log query returns "streams" (each with values of
 * [timestamp, line]); a count query returns a "vector" (each with one value of [timestamp, number]).
 */
public record LokiResponse(String status, Data data) {

    public record Data(String resultType, List<Result> result) {
    }

    public record Result(Map<String, String> stream, List<List<String>> values, List<String> value) {
    }
}
