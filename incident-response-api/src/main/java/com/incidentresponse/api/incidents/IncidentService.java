package com.incidentresponse.api.incidents;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.incidentresponse.api.incidents.dto.CreateIncidentRequest;
import com.incidentresponse.api.incidents.dto.IncidentResponse;
import com.incidentresponse.api.incidents.dto.UpdateIncidentRequest;
import com.incidentresponse.api.monitored_services.MonitoredService;
import com.incidentresponse.api.monitored_services.MonitoredServiceRepository;
import com.incidentresponse.api.shared.NotFoundException;
import com.incidentresponse.api.users.User;
import com.incidentresponse.api.users.UserRepository;

@Service 
public class IncidentService {
    private final IncidentRepository incidentRepository;
    private final UserRepository userRepository;
    private final MonitoredServiceRepository monitoredServiceRepository;

    public IncidentService(
        IncidentRepository incidentRepository,
        UserRepository userRepository,
        MonitoredServiceRepository monitoredServiceRepository) {
        this.incidentRepository = incidentRepository;
        this.userRepository = userRepository;
        this.monitoredServiceRepository = monitoredServiceRepository;
    }

    @Transactional(readOnly = true)
    public Page<IncidentResponse> getIncidents(
            IncidentStatus status, Severity severity, UUID serviceId, Pageable pageable) {
        Specification<Incident> filters = Specification.allOf(
            IncidentSpecifications.hasStatus(status),
            IncidentSpecifications.hasSeverity(severity),
            IncidentSpecifications.hasService(serviceId));
        return incidentRepository.findAll(filters, pageable).map(IncidentResponse::from);
    }

    @Transactional(readOnly = true)
    public IncidentResponse getIncidentById(UUID id) {
        Incident incident = incidentRepository.findById(id)
            .orElseThrow(() -> new NotFoundException("Incident not found: " + id));
        return IncidentResponse.from(incident);
    }

    @Transactional
    public IncidentResponse createIncident(CreateIncidentRequest request){
        User user = userRepository.findById(request.getUserId())
            .orElseThrow(() -> new NotFoundException(
                "User not found: " + request.getUserId()));
        MonitoredService service = findService(request.getServiceId());

        Incident incident = new Incident(
            user,
            request.getTitle(),
            request.getDescription(),
            service,
            request.getSeverity()
        );
        return IncidentResponse.from(incidentRepository.saveAndFlush(incident)); // flush so @CreationTimestamp is set before mapping
    }

    @Transactional
    public IncidentResponse updateIncident(UUID id, UpdateIncidentRequest request) {
        Incident incident = incidentRepository.findById(id)
            .orElseThrow(() -> new NotFoundException("Incident not found: " + id));

        // PATCH semantics: only overwrite the fields the client actually sent.
        if (request.getServiceId() != null) incident.setService(findService(request.getServiceId()));
        if (request.getTitle() != null) incident.setTitle(request.getTitle());
        if (request.getDescription() != null) incident.setDescription(request.getDescription());
        if (request.getSeverity() != null) incident.setSeverity(request.getSeverity());
        if (request.getStatus() != null) incident.transitionTo(request.getStatus());

        // No save() needed: the entity is managed, so Hibernate writes the changes on commit.
        // flush() makes that happen now so @UpdateTimestamp is set before mapping.
        incidentRepository.flush();
        return IncidentResponse.from(incident);
    }

    private MonitoredService findService(UUID serviceId) {
        return monitoredServiceRepository.findById(serviceId)
            .orElseThrow(() -> new NotFoundException("Service not found: " + serviceId));
    }
}
