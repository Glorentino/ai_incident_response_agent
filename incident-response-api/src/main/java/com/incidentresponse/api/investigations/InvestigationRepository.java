package com.incidentresponse.api.investigations;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface InvestigationRepository extends JpaRepository<Investigation, UUID> {

    boolean existsByIncidentIdAndStatusIn(UUID incidentId, Collection<InvestigationStatus> statuses);

    List<Investigation> findByIncidentIdOrderByCreatedAtDesc(UUID incidentId);
}
