package com.incidentresponse.api.incidents;

/**
 * Lifecycle of an incident:
 *
 * <pre>
 * OPEN -> INVESTIGATING -> RESOLVED -> CLOSED
 *               ^              |
 *               +--------------+   (reopened)
 * </pre>
 */
public enum IncidentStatus {
    OPEN,
    INVESTIGATING,
    RESOLVED,
    CLOSED;

    public boolean canTransitionTo(IncidentStatus next) {
        return switch (this) {
            case OPEN -> next == INVESTIGATING;
            case INVESTIGATING -> next == RESOLVED;
            case RESOLVED -> next == INVESTIGATING || next == CLOSED;
            case CLOSED -> false;
        };
    }
}
