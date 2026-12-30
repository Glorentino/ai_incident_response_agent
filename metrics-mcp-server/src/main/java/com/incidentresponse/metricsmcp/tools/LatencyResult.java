package com.incidentresponse.metricsmcp.tools;

import java.util.List;

/** @param endpoints endpoints that had traffic in the window, slowest first */
public record LatencyResult(String service, int minutes, List<EndpointLatency> endpoints, String summary) {
}
