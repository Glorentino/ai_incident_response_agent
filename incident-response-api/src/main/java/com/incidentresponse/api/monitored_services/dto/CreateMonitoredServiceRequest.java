package com.incidentresponse.api.monitored_services.dto;

import com.incidentresponse.api.monitored_services.Environment;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public class CreateMonitoredServiceRequest {
    
    @NotBlank
    @Size(max = 255) // matches the column length in V2
    private String name;

    @NotNull 
    private Environment environment;

    public String getName() { return name; }
    public Environment getEnvironment() { return environment; } 
}
