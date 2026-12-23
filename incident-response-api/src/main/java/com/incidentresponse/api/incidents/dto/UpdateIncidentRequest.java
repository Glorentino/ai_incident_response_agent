package com.incidentresponse.api.incidents.dto;

import java.util.UUID;

import com.incidentresponse.api.incidents.IncidentStatus;
import com.incidentresponse.api.incidents.Severity;

import jakarta.validation.constraints.Size;

/**
 * Partial update (PATCH): every field is optional, and a null field means "leave unchanged".
 */
public class UpdateIncidentRequest {
    private UUID serviceId;

    @Size(max = 200)
    private String title;

    @Size(max = 2000)
    private String description;

    private Severity severity;
    private IncidentStatus status;

    public UUID getServiceId() { return serviceId; }
    public String getTitle() { return title; }
    public String getDescription() { return description; }
    public Severity getSeverity() { return severity; }
    public IncidentStatus getStatus() { return status; }
}
