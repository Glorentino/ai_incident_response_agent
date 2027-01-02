package com.incidentresponse.api.monitored_services;

import java.util.List;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.incidentresponse.api.monitored_services.dto.CreateMonitoredServiceRequest;
import com.incidentresponse.api.monitored_services.dto.IntegrationsRequest;
import com.incidentresponse.api.monitored_services.dto.MonitoredServiceResponse;

import jakarta.validation.Valid;

@RestController 
@RequestMapping("/api/monitored_services")
public class MonitoredServiceController {
    private final MonitoredServiceService monitoredServiceService;

    public MonitoredServiceController(MonitoredServiceService monitoredServiceService) {
        this.monitoredServiceService = monitoredServiceService;
    }

    @PostMapping
    public ResponseEntity<MonitoredServiceResponse> createMonitoredService(@Valid @RequestBody CreateMonitoredServiceRequest request) {
        MonitoredServiceResponse created = monitoredServiceService.create(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping
    public ResponseEntity<List<MonitoredServiceResponse>> getAllMonitoredServices() {
        return ResponseEntity.ok(monitoredServiceService.getAll());
    }

    @GetMapping("/{id}")
    public ResponseEntity<MonitoredServiceResponse> getMonitoredService(@PathVariable UUID id) {
        return ResponseEntity.ok(monitoredServiceService.getById(id));
    }

    @PutMapping("/{id}/integrations")
    public ResponseEntity<MonitoredServiceResponse> updateIntegrations(
            @PathVariable UUID id, @Valid @RequestBody IntegrationsRequest request) {
        return ResponseEntity.ok(monitoredServiceService.updateIntegrations(id, request));
    }
}
