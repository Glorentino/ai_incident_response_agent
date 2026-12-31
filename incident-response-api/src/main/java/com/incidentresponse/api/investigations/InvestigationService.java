package com.incidentresponse.api.investigations;

import java.util.List;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.incidentresponse.api.incidents.Incident;
import com.incidentresponse.api.incidents.IncidentRepository;
import com.incidentresponse.api.incidents.IncidentStatus;
import com.incidentresponse.api.investigations.dto.InvestigationDetailResponse;
import com.incidentresponse.api.investigations.dto.InvestigationResponse;
import com.incidentresponse.api.shared.ConflictException;
import com.incidentresponse.api.shared.NotFoundException;
import com.incidentresponse.api.tool_executions.ToolCall;
import com.incidentresponse.api.tool_executions.ToolExecution;
import com.incidentresponse.api.tool_executions.ToolExecutionRepository;

@Service
public class InvestigationService {
    private static final List<InvestigationStatus> ACTIVE =
        List.of(InvestigationStatus.PENDING, InvestigationStatus.RUNNING);

    private final InvestigationRepository investigationRepository;
    private final ToolExecutionRepository toolExecutionRepository;
    private final IncidentRepository incidentRepository;

    public InvestigationService(
        InvestigationRepository investigationRepository,
        ToolExecutionRepository toolExecutionRepository,
        IncidentRepository incidentRepository
    ) {
        this.investigationRepository = investigationRepository;
        this.toolExecutionRepository = toolExecutionRepository;
        this.incidentRepository = incidentRepository;
    }

    @Transactional
    public InvestigationResponse create(UUID incidentId) {
        Incident incident = incidentRepository.findById(incidentId)
            .orElseThrow(() -> new NotFoundException("Incident not found: " + incidentId));

        if (incident.getStatus() == IncidentStatus.CLOSED) {
            throw new ConflictException("Cannot investigate a closed incident: " + incidentId);
        }
        if (investigationRepository.existsByIncidentIdAndStatusIn(incidentId, ACTIVE)) {
            throw alreadyRunning(incidentId);
        }

        try {
            return InvestigationResponse.from(
                investigationRepository.saveAndFlush(new Investigation(incident)));
        } catch (DataIntegrityViolationException ex) {
            // Another request started one after our check; the partial unique index caught it
            throw alreadyRunning(incidentId);
        }
    }

    @Transactional(readOnly = true)
    public List<InvestigationResponse> getForIncident(UUID incidentId) {
        if (!incidentRepository.existsById(incidentId)) {
            throw new NotFoundException("Incident not found: " + incidentId);
        }
        return investigationRepository.findByIncidentIdOrderByCreatedAtDesc(incidentId)
            .stream()
            .map(InvestigationResponse::from)
            .toList();
    }

    @Transactional(readOnly = true)
    public InvestigationDetailResponse getById(UUID id) {
        Investigation investigation = findInvestigation(id);
        List<ToolExecution> executions = toolExecutionRepository.findByInvestigationIdOrderByCreatedAtAsc(id);
        return InvestigationDetailResponse.from(investigation, executions);
    }

    // ---- Used by the investigation runner (the agent), not by the controller ----
    // Each one loads the investigation and calls the entity method that enforces the lifecycle.
    // No save() is needed: changes to a loaded entity are written when the transaction commits.

    @Transactional
    public void start(UUID id) {
        findInvestigation(id).start();
    }

    @Transactional
    public void complete(UUID id, String rootCause) {
        findInvestigation(id).complete(rootCause);
    }

    @Transactional
    public void fail(UUID id, String reason) {
        findInvestigation(id).fail(reason);
    }

    /**
     * Records one tool call. A new entity isn't tracked yet, so this one does need save().
     *
     * <p>REQUIRES_NEW: the row commits on its own, straight away. If the investigation fails later,
     * the calls that led up to the failure are still there to look at.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordToolExecution(UUID id, ToolCall call) {
        Investigation investigation = findInvestigation(id);
        toolExecutionRepository.save(new ToolExecution(investigation, call));
    }

    private Investigation findInvestigation(UUID id) {
        return investigationRepository.findById(id)
            .orElseThrow(() -> new NotFoundException("Investigation not found: " + id));
    }

    private static ConflictException alreadyRunning(UUID incidentId) {
        return new ConflictException("An investigation is already running for incident " + incidentId);
    }
}
