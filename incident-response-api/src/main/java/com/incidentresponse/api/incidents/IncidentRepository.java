package com.incidentresponse.api.incidents;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface IncidentRepository extends JpaRepository<Incident, UUID>, JpaSpecificationExecutor<Incident> {

    // Loads each incident's service in the same query. Without this, listing runs extra queries
    // to load the services one by one (the N+1 problem).
    @Override
    @EntityGraph(attributePaths = "service")
    Page<Incident> findAll(Specification<Incident> spec, Pageable pageable);
}
