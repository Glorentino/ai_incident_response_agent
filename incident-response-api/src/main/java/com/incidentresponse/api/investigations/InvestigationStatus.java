package com.incidentresponse.api.investigations;

public enum InvestigationStatus {
    PENDING,
    RUNNING,
    COMPLETED,
    FAILED;

    public boolean canTransitionTo(InvestigationStatus next) {
        return switch (this) {
            case PENDING -> next == RUNNING || next == FAILED;
            case RUNNING -> next == COMPLETED || next == FAILED;
            case COMPLETED, FAILED -> false;
        };
    }

    public boolean isFinished() {
        return this == COMPLETED || this == FAILED;
    }
}
