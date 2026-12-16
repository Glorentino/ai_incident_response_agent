package com.incidentresponse.api.incidents.dto;

import java.util.UUID;

import com.incidentresponse.api.incidents.IncidentStatus;
import com.incidentresponse.api.incidents.Severity;

/**
 * Partial update (PATCH): every field is optional, and a null field means "leave unchanged".
 */
public class UpdateIncidentRequest {
    private UUID serviceId;
    private Severity severity;
    private IncidentStatus status;

    public UUID getServiceId() { return serviceId; }
    public Severity getSeverity() { return severity; }
    public IncidentStatus getStatus() { return status; }
}
