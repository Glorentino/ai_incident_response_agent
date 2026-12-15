package com.incidentresponse.api.investigations;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface InvestigationRepository extends JpaRepository<Investigation, UUID> {

}
