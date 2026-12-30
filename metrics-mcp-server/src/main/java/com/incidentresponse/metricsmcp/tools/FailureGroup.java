package com.incidentresponse.metricsmcp.tools;

/** Failed requests that share an endpoint, status and exception, with how many there were. */
public record FailureGroup(String method, String uri, String status, String exception, long count) {
}
