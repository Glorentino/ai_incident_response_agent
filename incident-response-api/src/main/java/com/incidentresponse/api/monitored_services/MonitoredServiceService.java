package com.incidentresponse.api.monitored_services;

import java.util.List;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.incidentresponse.api.monitored_services.dto.CreateMonitoredServiceRequest;
import com.incidentresponse.api.monitored_services.dto.IntegrationsRequest;
import com.incidentresponse.api.monitored_services.dto.MonitoredServiceResponse;
import com.incidentresponse.api.shared.ConflictException;
import com.incidentresponse.api.shared.NotFoundException;

@Service
public class MonitoredServiceService {
    private final MonitoredServiceRepository monitoredServiceRepository;

    public MonitoredServiceService(
        MonitoredServiceRepository monitoredServiceRepository
    ) {
        this.monitoredServiceRepository = monitoredServiceRepository;
    }

    @Transactional(readOnly = true)
    public List<MonitoredServiceResponse> getAll() {
        return monitoredServiceRepository.findAll(Sort.by("name"))
            .stream()
            .map(MonitoredServiceResponse::from)
            .toList();
    }

    @Transactional(readOnly = true)
    public MonitoredServiceResponse getById(UUID id) {
        MonitoredService monitoredService = monitoredServiceRepository.findById(id)
            .orElseThrow(() -> new NotFoundException("Service not found: " + id));
        return MonitoredServiceResponse.from(monitoredService);
    }

    @Transactional
    public MonitoredServiceResponse create(CreateMonitoredServiceRequest request) {
        if (monitoredServiceRepository.existsByNameAndEnvironment(request.getName(), request.getEnvironment())) {
            throw alreadyExists(request);
        }

        MonitoredService monitoredService = new MonitoredService(
            request.getName(),
            request.getEnvironment(),
            request.toIntegrations()
        );
        try {
            // flush so @CreationTimestamp is set before mapping, and a duplicate fails here instead of on commit
            return MonitoredServiceResponse.from(monitoredServiceRepository.saveAndFlush(monitoredService));
        } catch (DataIntegrityViolationException ex) {
            // Another request saved the same service after our check, and the unique constraint caught it.
            // The request is already validated, so no other constraint can fail here.
            throw alreadyExists(request);
        }
    }

    @Transactional
    public MonitoredServiceResponse updateIntegrations(UUID id, IntegrationsRequest request) {
        MonitoredService monitoredService = find(id);
        monitoredService.setIntegrations(request.toIntegrations());
        // flush so @UpdateTimestamp is set before mapping
        return MonitoredServiceResponse.from(monitoredServiceRepository.saveAndFlush(monitoredService));
    }

    private MonitoredService find(UUID id) {
        return monitoredServiceRepository.findById(id)
            .orElseThrow(() -> new NotFoundException("Service not found: " + id));
    }

    private static ConflictException alreadyExists(CreateMonitoredServiceRequest request) {
        return new ConflictException(
            "Service already exists: " + request.getName() + " (" + request.getEnvironment() + ")");
    }
}
