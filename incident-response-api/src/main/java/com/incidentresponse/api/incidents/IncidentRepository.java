package com.incidentresponse.api.incidents;

import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IncidentRepository extends JpaRepository<Incident, UUID> {

    // Loads each incident's service in the same query. Without this, listing runs extra queries
    // to load the services one by one (the N+1 problem).
    @Override
    @EntityGraph(attributePaths = "service")
    List<Incident> findAll(Sort sort);
}
