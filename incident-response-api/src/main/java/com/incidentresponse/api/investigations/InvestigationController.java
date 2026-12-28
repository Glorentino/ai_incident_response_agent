package com.incidentresponse.api.investigations;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import com.incidentresponse.api.investigations.dto.InvestigationDetailResponse;
import com.incidentresponse.api.investigations.dto.InvestigationResponse;

@RestController 
public class InvestigationController {
    private final InvestigationService investigationService;

    public InvestigationController(
        InvestigationService investigationService
    ) {
        this.investigationService = investigationService;
    }

    @PostMapping("/api/incidents/{incidentId}/investigations")
    public ResponseEntity<InvestigationResponse> startInvestigation(@PathVariable UUID incidentId) {
        return ResponseEntity.accepted().body(investigationService.create(incidentId));
    }

    @GetMapping("/api/incidents/{incidentId}/investigations")
    public ResponseEntity<List<InvestigationResponse>> getInvestigations(@PathVariable UUID incidentId) {
        return ResponseEntity.ok(investigationService.getForIncident(incidentId));
    }

    @GetMapping("/api/investigations/{id}")
    public ResponseEntity<InvestigationDetailResponse> getInvestigationById(@PathVariable UUID id) {
        return ResponseEntity.ok(investigationService.getById(id));
    }
}
