package com.incidentresponse.api.incidents.dto;

import java.util.UUID;

import com.incidentresponse.api.incidents.Severity;

import jakarta.validation.constraints.NotNull;

public class CreateIncidentRequest {

    @NotNull
    private UUID userId;

    @NotNull
    private UUID serviceId;

    @NotNull
    private Severity severity;

    public UUID getUserId() { return userId; }
    public UUID getServiceId() { return serviceId; }
    public Severity getSeverity() { return severity; }

}
