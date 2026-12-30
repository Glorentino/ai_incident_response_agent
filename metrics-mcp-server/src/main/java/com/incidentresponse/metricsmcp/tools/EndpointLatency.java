package com.incidentresponse.metricsmcp.tools;

/**
 * @param averageMs         average response time in the window
 * @param baselineAverageMs average in the hour before the window, to compare against; null if
 *                          there was no traffic then
 * @param recentPeakMs      slowest single request recently. Spring keeps this for about two minutes,
 *                          so it can include requests from just before the window
 */
public record EndpointLatency(
    String method,
    String uri,
    long requests,
    double averageMs,
    Double baselineAverageMs,
    Double recentPeakMs) {
}
