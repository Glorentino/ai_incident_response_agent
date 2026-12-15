package com.incidentresponse.api.investigations;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import com.incidentresponse.api.incidents.Incident;
import com.incidentresponse.api.shared.Status;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "investigations")
public class Investigation {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "incident_id", nullable = false)
    private Incident incident;

    @Column(name = "root_cause", columnDefinition = "text")
    private String rootCause;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private Status status;

    /** Duration in milliseconds; null until the investigation completes. */
    @Column(name = "duration_ms")
    private Long durationMs;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Investigation() {}

    public Investigation(
        Incident incident,
        String rootCause,
        Status status,
        Long durationMs
    ) {
        this.incident = incident;
        this.rootCause = rootCause;
        this.status = status;
        this.durationMs = durationMs;
    }

    public UUID getId() { return id; }
    public Incident getIncident() { return incident; }
    public String getRootCause() { return rootCause; }
    public Status getStatus() { return status; }
    public Long getDurationMs() { return durationMs; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    public void setIncident(Incident incident) { this.incident = incident; }
    public void setRootCause(String rootCause) { this.rootCause = rootCause; }
    public void setStatus(Status status) { this.status = status; }
    public void setDurationMs(Long durationMs) { this.durationMs = durationMs; }
}
