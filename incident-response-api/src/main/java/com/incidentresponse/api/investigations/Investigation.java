package com.incidentresponse.api.investigations;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import com.incidentresponse.api.incidents.Incident;
import com.incidentresponse.api.shared.ConflictException;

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

/**
 * One AI investigation of an incident. The status only changes through
 * {@link #start()}, {@link #complete(String)} and {@link #fail(String)}, so the
 * fields that belong to each status are always set together.
 */
@Entity
@Table(name = "investigations")
public class Investigation {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "incident_id", nullable = false)
    private Incident incident;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private InvestigationStatus status;

    /** Set when the investigation completes. */
    @Column(name = "root_cause", columnDefinition = "text")
    private String rootCause;

    /** Set when the investigation fails. */
    @Column(name = "failure_reason", columnDefinition = "text")
    private String failureReason;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    /** Time from start to finish in milliseconds; null until it finishes, or if it failed before starting. */
    @Column(name = "duration_ms")
    private Long durationMs;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Investigation() {}

    /** Every investigation starts as PENDING, with nothing found yet. */
    public Investigation(Incident incident) {
        this.incident = incident;
        this.status = InvestigationStatus.PENDING;
    }

    public void start() {
        moveTo(InvestigationStatus.RUNNING);
        this.startedAt = Instant.now();
    }

    public void complete(String rootCause) {
        moveTo(InvestigationStatus.COMPLETED);
        this.rootCause = rootCause;
        finish();
    }

    public void fail(String reason) {
        moveTo(InvestigationStatus.FAILED);
        this.failureReason = reason;
        finish();
    }

    private void moveTo(InvestigationStatus next) {
        if (!status.canTransitionTo(next)) {
            throw new ConflictException("Cannot move investigation from " + status + " to " + next);
        }
        this.status = next;
    }

    private void finish() {
        this.completedAt = Instant.now();
        if (startedAt != null) {
            this.durationMs = Duration.between(startedAt, completedAt).toMillis();
        }
    }

    public UUID getId() { return id; }
    public Incident getIncident() { return incident; }
    public InvestigationStatus getStatus() { return status; }
    public String getRootCause() { return rootCause; }
    public String getFailureReason() { return failureReason; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getCompletedAt() { return completedAt; }
    public Long getDurationMs() { return durationMs; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
