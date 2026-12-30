package com.incidentresponse.logsmcp.loki;

/** Loki refused a query or couldn't be reached. The message is safe to show to the model. */
public class LokiException extends RuntimeException {

    public LokiException(String message) {
        super(message);
    }
}
