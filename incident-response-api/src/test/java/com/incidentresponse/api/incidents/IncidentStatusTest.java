package com.incidentresponse.api.incidents;

import static com.incidentresponse.api.incidents.IncidentStatus.CLOSED;
import static com.incidentresponse.api.incidents.IncidentStatus.INVESTIGATING;
import static com.incidentresponse.api.incidents.IncidentStatus.OPEN;
import static com.incidentresponse.api.incidents.IncidentStatus.RESOLVED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.incidentresponse.api.shared.ConflictException;

/** Plain unit tests: no Spring and no database. */
class IncidentStatusTest {

    private static final Map<IncidentStatus, Set<IncidentStatus>> ALLOWED = Map.of(
        OPEN, Set.of(INVESTIGATING),
        INVESTIGATING, Set.of(RESOLVED),
        RESOLVED, Set.of(INVESTIGATING, CLOSED),
        CLOSED, Set.of()
    );

    /** Runs once per status, and checks it against every possible next status. */
    @ParameterizedTest
    @EnumSource(IncidentStatus.class)
    void canTransitionTo_allowsOnlyTheListedMoves(IncidentStatus from) {
        for (IncidentStatus to : IncidentStatus.values()) {
            assertThat(from.canTransitionTo(to))
                .as("%s -> %s", from, to)
                .isEqualTo(ALLOWED.get(from).contains(to));
        }
    }

    @Test
    void newIncident_startsOpen() {
        assertThat(newIncident().getStatus()).isEqualTo(OPEN);
    }

    @Test
    void transitionTo_validMove_changesStatus() {
        Incident incident = newIncident();

        incident.transitionTo(INVESTIGATING);

        assertThat(incident.getStatus()).isEqualTo(INVESTIGATING);
    }

    @Test
    void transitionTo_sameStatus_doesNothing() {
        Incident incident = newIncident();

        incident.transitionTo(OPEN);

        assertThat(incident.getStatus()).isEqualTo(OPEN);
    }

    @Test
    void transitionTo_invalidMove_throwsAndKeepsStatus() {
        Incident incident = newIncident();

        assertThatThrownBy(() -> incident.transitionTo(CLOSED))
            .isInstanceOf(ConflictException.class)
            .hasMessage("Cannot move incident from OPEN to CLOSED");
        assertThat(incident.getStatus()).isEqualTo(OPEN);
    }

    // Only the status rules matter here, so the other fields are left empty.
    private static Incident newIncident() {
        return new Incident(null, "Test incident", null, null, Severity.LOW);
    }
}
