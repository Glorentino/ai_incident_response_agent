package com.incidentresponse.metricsmcp.tools;

import java.util.List;

/**
 * @param errorPercent share of requests that failed with a 5xx status; null when there was no
 *                     traffic, because then there is nothing to measure (it is not 0%)
 * @param failures     the failed requests grouped by endpoint, status and exception, largest first
 */
public record ErrorRateResult(
    String service,
    int minutes,
    long totalRequests,
    long failedRequests,
    Double errorPercent,
    List<FailureGroup> failures,
    String summary) {
}
