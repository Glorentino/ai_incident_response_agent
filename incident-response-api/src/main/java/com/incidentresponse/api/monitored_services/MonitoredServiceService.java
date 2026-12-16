package com.incidentresponse.api.monitored_services;

import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.incidentresponse.api.monitored_services.dto.CreateMonitoredServiceRequest;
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
        // Gives the client a clear 409. The unique constraint in V2 still guards against two simultaneous requests.
        if (monitoredServiceRepository.existsByNameAndEnvironment(request.getName(), request.getEnvironment())) {
            throw new ConflictException(
                "Service already exists: " + request.getName() + " (" + request.getEnvironment() + ")");
        }

        MonitoredService monitoredService = new MonitoredService(
            request.getName(),
            request.getEnvironment()
        );
        return MonitoredServiceResponse.from(monitoredServiceRepository.saveAndFlush(monitoredService)); // flush so @CreationTimestamp is set before mapping
    }
}
