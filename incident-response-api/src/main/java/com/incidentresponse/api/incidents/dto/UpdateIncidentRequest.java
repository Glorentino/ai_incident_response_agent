package com.incidentresponse.api.incidents.dto;

import java.util.UUID;

import com.incidentresponse.api.incidents.Severity;
import com.incidentresponse.api.shared.Status;

/**
 * Partial update (PATCH): every field is optional, and a null field means "leave unchanged".
 */
public class UpdateIncidentRequest {
    private UUID serviceId;
    private Severity severity;
    private Status status;

    public UUID getServiceId() { return serviceId; }
    public Severity getSeverity() { return severity; }
    public Status getStatus() { return status; }
}
