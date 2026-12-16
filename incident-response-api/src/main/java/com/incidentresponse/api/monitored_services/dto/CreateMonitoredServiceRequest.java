package com.incidentresponse.api.monitored_services.dto;

import com.incidentresponse.api.monitored_services.Environment;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public class CreateMonitoredServiceRequest {
    
    @NotBlank 
    private String name;

    @NotNull 
    private Environment environment;

    public String getName() { return name; }
    public Environment getEnvironment() { return environment; } 
}
