package com.incidentresponse.api.monitored_services.dto;

import com.incidentresponse.api.monitored_services.Environment;
import com.incidentresponse.api.monitored_services.Integrations;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public class CreateMonitoredServiceRequest {
    
    @NotBlank
    @Size(max = 255) // matches the column length in V2
    private String name;

    @NotNull 
    private Environment environment;

    @Valid 
    private IntegrationsRequest integrations;

    public String getName() { return name; }
    public Environment getEnvironment() { return environment; } 
    public IntegrationsRequest getIntegrations() { return integrations; }

    public Integrations toIntegrations() {
        return integrations == null ? Integrations.NONE : integrations.toIntegrations();
    }
}
