package com.incidentresponse.metricsmcp.prometheus;

/** Prometheus refused a query or couldn't be reached. The message is safe to show to the model. */
public class PrometheusException extends RuntimeException {

    public PrometheusException(String message) {
        super(message);
    }
}
