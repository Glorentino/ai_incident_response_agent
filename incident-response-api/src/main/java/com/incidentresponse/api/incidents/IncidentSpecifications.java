package com.incidentresponse.api.incidents;

import java.util.UUID;

import org.springframework.data.jpa.domain.Specification;

/** Reusable WHERE conditions for incidents. A null argument means "don't filter on this". */
final class IncidentSpecifications {

    private IncidentSpecifications() {}

    static Specification<Incident> hasStatus(IncidentStatus status) {
        return (root, query, cb) -> status == null ? null : cb.equal(root.get("status"), status);
    }

    static Specification<Incident> hasSeverity(Severity severity) {
        return (root, query, cb) -> severity == null ? null : cb.equal(root.get("severity"), severity);
    }

    static Specification<Incident> hasService(UUID serviceId) {
        return (root, query, cb) -> serviceId == null ? null : cb.equal(root.get("service").get("id"), serviceId);
    }
}
