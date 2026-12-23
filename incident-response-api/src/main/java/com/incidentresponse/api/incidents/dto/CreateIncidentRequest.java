package com.incidentresponse.api.incidents.dto;

import java.util.UUID;

import com.incidentresponse.api.incidents.Severity;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public class CreateIncidentRequest {

    @NotNull
    private UUID userId;

    @NotNull
    private UUID serviceId;

    @NotBlank
    @Size(max = 200)
    private String title;

    @Size(max = 2000)
    private String description;

    @NotNull
    private Severity severity;

    public UUID getUserId() { return userId; }
    public UUID getServiceId() { return serviceId; }
    public String getTitle() { return title; }
    public String getDescription() { return description; }
    public Severity getSeverity() { return severity; }

}
