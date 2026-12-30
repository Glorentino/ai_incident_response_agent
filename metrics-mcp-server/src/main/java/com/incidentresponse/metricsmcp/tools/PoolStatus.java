package com.incidentresponse.metricsmcp.tools;

/**
 * One database connection pool.
 *
 * @param active        connections in use right now
 * @param idle          connections free right now
 * @param pending       requests waiting for a connection right now
 * @param peakActive    the most connections in use at once during the window
 * @param timeouts      requests that gave up waiting for a connection during the window. This, not
 *                      a high usage figure on its own, is what shows the pool is too small
 * @param averageWaitMs average time a request waited to get a connection; null without traffic
 */
public record PoolStatus(
    String pool,
    int max,
    int active,
    int idle,
    int pending,
    int peakActive,
    long timeouts,
    Double averageWaitMs) {
}
