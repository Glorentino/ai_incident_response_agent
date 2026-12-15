package com.incidentresponse.api.incidents.dto;

import java.util.UUID;

import com.incidentresponse.api.incidents.Severity;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public class CreateIncidentRequest {

    @NotNull
    private UUID userId;

    @NotBlank
    private String service;

    @NotNull
    private Severity severity;

    public UUID getUserId() { return userId; }
    public String getService() { return service; }
    public Severity getSeverity() { return severity; }

}
