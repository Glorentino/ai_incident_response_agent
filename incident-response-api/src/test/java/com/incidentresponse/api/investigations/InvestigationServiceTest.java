package com.incidentresponse.api.investigations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;

import com.incidentresponse.api.incidents.Incident;
import com.incidentresponse.api.incidents.IncidentRepository;
import com.incidentresponse.api.incidents.IncidentStatus;
import com.incidentresponse.api.investigations.dto.InvestigationDetailResponse;
import com.incidentresponse.api.investigations.dto.InvestigationResponse;
import com.incidentresponse.api.shared.ConflictException;
import com.incidentresponse.api.shared.NotFoundException;
import com.incidentresponse.api.tool_executions.ToolCall;
import com.incidentresponse.api.tool_executions.ToolExecution;
import com.incidentresponse.api.tool_executions.ToolExecutionStatus;
import com.incidentresponse.api.tool_executions.ToolExecutionRepository;

/**
 * Unit tests for {@link InvestigationService}: the repositories are mocks, so no database or
 * Spring context is involved. Each test controls exactly what the "database" returns, which
 * makes cases like a lost race reproducible every time.
 */
class InvestigationServiceTest {

    private static final UUID INCIDENT_ID = UUID.randomUUID();
    private static final UUID INVESTIGATION_ID = UUID.randomUUID();

    private final InvestigationRepository investigationRepository = mock(InvestigationRepository.class);
    private final ToolExecutionRepository toolExecutionRepository = mock(ToolExecutionRepository.class);
    private final IncidentRepository incidentRepository = mock(IncidentRepository.class);
    private final InvestigationService service =
        new InvestigationService(investigationRepository, toolExecutionRepository, incidentRepository);

    /**
     * An incident whose id and status the test decides. A mock, because a real one only gets an id when saved.
     * Call it on its own line, never inside another when(...): Mockito can't start a new stubbing
     * while the outer one is unfinished.
     */
    private Incident incident(IncidentStatus status) {
        Incident incident = mock(Incident.class);
        when(incident.getId()).thenReturn(INCIDENT_ID);
        when(incident.getStatus()).thenReturn(status);
        return incident;
    }

    /** Makes findById return a real investigation, so the entity's own lifecycle rules run. */
    private Investigation storedInvestigation() {
        Investigation investigation = new Investigation(incident(IncidentStatus.OPEN));
        when(investigationRepository.findById(INVESTIGATION_ID)).thenReturn(Optional.of(investigation));
        return investigation;
    }

    @Nested
    class Create {

        @BeforeEach
        void saveReturnsWhatItIsGiven() {
            when(investigationRepository.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
        }

        @Test
        void openIncident_createsPendingInvestigation() {
            Incident incident = incident(IncidentStatus.OPEN);
            when(incidentRepository.findById(INCIDENT_ID)).thenReturn(Optional.of(incident));

            InvestigationResponse response = service.create(INCIDENT_ID);

            assertThat(response.getStatus()).isEqualTo(InvestigationStatus.PENDING);
            assertThat(response.getIncidentId()).isEqualTo(INCIDENT_ID);
            assertThat(response.getRootCause()).isNull();
            assertThat(response.getDurationMs()).isNull();
            verify(investigationRepository).saveAndFlush(argThat(saved -> saved.getIncident() == incident));
        }

        @Test
        void resolvedIncident_canBeInvestigated() {
            Incident incident = incident(IncidentStatus.RESOLVED);
            when(incidentRepository.findById(INCIDENT_ID)).thenReturn(Optional.of(incident));

            assertThat(service.create(INCIDENT_ID).getStatus()).isEqualTo(InvestigationStatus.PENDING);
        }

        @Test
        void checksForPendingAndRunningInvestigations() {
            Incident incident = incident(IncidentStatus.OPEN);
            when(incidentRepository.findById(INCIDENT_ID)).thenReturn(Optional.of(incident));

            service.create(INCIDENT_ID);

            verify(investigationRepository).existsByIncidentIdAndStatusIn(eq(INCIDENT_ID), argThat(statuses ->
                statuses.size() == 2
                    && statuses.contains(InvestigationStatus.PENDING)
                    && statuses.contains(InvestigationStatus.RUNNING)));
        }

        @Test
        void unknownIncident_throwsNotFound() {
            when(incidentRepository.findById(INCIDENT_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.create(INCIDENT_ID))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Incident not found: " + INCIDENT_ID);
            verify(investigationRepository, never()).saveAndFlush(any());
        }

        @Test
        void closedIncident_throwsConflict() {
            Incident incident = incident(IncidentStatus.CLOSED);
            when(incidentRepository.findById(INCIDENT_ID)).thenReturn(Optional.of(incident));

            assertThatThrownBy(() -> service.create(INCIDENT_ID))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Cannot investigate a closed incident: " + INCIDENT_ID);
            verify(investigationRepository, never()).saveAndFlush(any());
        }

        @Test
        void investigationAlreadyActive_throwsConflict() {
            Incident incident = incident(IncidentStatus.OPEN);
            when(incidentRepository.findById(INCIDENT_ID)).thenReturn(Optional.of(incident));
            when(investigationRepository.existsByIncidentIdAndStatusIn(eq(INCIDENT_ID), any())).thenReturn(true);

            assertThatThrownBy(() -> service.create(INCIDENT_ID))
                .isInstanceOf(ConflictException.class)
                .hasMessage("An investigation is already running for incident " + INCIDENT_ID);
            verify(investigationRepository, never()).saveAndFlush(any());
        }

        /** The check finds nothing, but another request saved one first and the unique index rejects ours. */
        @Test
        void lostRaceAgainstAnotherRequest_throwsConflict() {
            Incident incident = incident(IncidentStatus.OPEN);
            when(incidentRepository.findById(INCIDENT_ID)).thenReturn(Optional.of(incident));
            when(investigationRepository.existsByIncidentIdAndStatusIn(eq(INCIDENT_ID), any())).thenReturn(false);
            when(investigationRepository.saveAndFlush(any()))
                .thenThrow(new DataIntegrityViolationException("uq_investigations_one_active_per_incident"));

            assertThatThrownBy(() -> service.create(INCIDENT_ID))
                .isInstanceOf(ConflictException.class)
                .hasMessage("An investigation is already running for incident " + INCIDENT_ID);
        }
    }

    @Nested
    class Read {

        @Test
        void getForIncident_returnsInvestigationsInRepositoryOrder() {
            Investigation newer = new Investigation(incident(IncidentStatus.OPEN));
            Investigation older = new Investigation(incident(IncidentStatus.OPEN));
            older.start();
            older.fail("Model provider timed out");
            when(incidentRepository.existsById(INCIDENT_ID)).thenReturn(true);
            when(investigationRepository.findByIncidentIdOrderByCreatedAtDesc(INCIDENT_ID)).thenReturn(List.of(newer, older));

            List<InvestigationResponse> responses = service.getForIncident(INCIDENT_ID);

            assertThat(responses).extracting(InvestigationResponse::getStatus)
                .containsExactly(InvestigationStatus.PENDING, InvestigationStatus.FAILED);
            assertThat(responses.get(1).getFailureReason()).isEqualTo("Model provider timed out");
        }

        /** An empty list would look like "no investigations yet" and hide a wrong id. */
        @Test
        void getForIncident_unknownIncident_throwsNotFound() {
            when(incidentRepository.existsById(INCIDENT_ID)).thenReturn(false);

            assertThatThrownBy(() -> service.getForIncident(INCIDENT_ID))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Incident not found: " + INCIDENT_ID);
        }

        @Test
        void getById_includesToolExecutionsInOrder() {
            Investigation investigation = storedInvestigation();
            when(toolExecutionRepository.findByInvestigationIdOrderByCreatedAtAsc(INVESTIGATION_ID)).thenReturn(List.of(
                new ToolExecution(investigation, new ToolCall("logs", "search_logs", "{\"level\":\"ERROR\"}",
                    ToolExecutionStatus.SUCCEEDED, "2 errors", null, 40L)),
                new ToolExecution(investigation, new ToolCall("metrics", "query_metrics", "{\"query\":\"up\"}",
                    ToolExecutionStatus.TIMED_OUT, null, "The metrics MCP server did not answer within 15 seconds.", 15_000L))));

            InvestigationDetailResponse detail = service.getById(INVESTIGATION_ID);

            assertThat(detail.getStatus()).isEqualTo(InvestigationStatus.PENDING);
            assertThat(detail.getToolExecutions()).hasSize(2);
            assertThat(detail.getToolExecutions().get(0).getToolName()).isEqualTo("search_logs");
            assertThat(detail.getToolExecutions().get(0).getInput()).isEqualTo("{\"level\":\"ERROR\"}");
            assertThat(detail.getToolExecutions().get(1).getToolName()).isEqualTo("query_metrics");
            assertThat(detail.getToolExecutions().get(1).getStatus()).isEqualTo(ToolExecutionStatus.TIMED_OUT);
            assertThat(detail.getToolExecutions().get(1).getError()).startsWith("The metrics MCP server did not answer");
        }

        @Test
        void getById_unknownInvestigation_throwsNotFound() {
            when(investigationRepository.findById(INVESTIGATION_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.getById(INVESTIGATION_ID))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Investigation not found: " + INVESTIGATION_ID);
        }
    }

    /** The methods the agent will call while it works. The rules themselves live in the entity. */
    @Nested
    class Lifecycle {

        @Test
        void start_movesPendingToRunning() {
            Investigation investigation = storedInvestigation();

            service.start(INVESTIGATION_ID);

            assertThat(investigation.getStatus()).isEqualTo(InvestigationStatus.RUNNING);
            assertThat(investigation.getStartedAt()).isNotNull();
            assertThat(investigation.getCompletedAt()).isNull();
        }

        @Test
        void complete_recordsRootCauseAndDuration() {
            Investigation investigation = storedInvestigation();
            service.start(INVESTIGATION_ID);

            service.complete(INVESTIGATION_ID, "Release 1.4.1 has no discount for MONITOR-01");

            assertThat(investigation.getStatus()).isEqualTo(InvestigationStatus.COMPLETED);
            assertThat(investigation.getRootCause()).isEqualTo("Release 1.4.1 has no discount for MONITOR-01");
            assertThat(investigation.getCompletedAt()).isNotNull();
            assertThat(investigation.getDurationMs()).isNotNull().isGreaterThanOrEqualTo(0L);
            assertThat(investigation.getFailureReason()).isNull();
        }

        @Test
        void fail_whileRunning_recordsReasonAndDuration() {
            Investigation investigation = storedInvestigation();
            service.start(INVESTIGATION_ID);

            service.fail(INVESTIGATION_ID, "Rate limited by the model provider");

            assertThat(investigation.getStatus()).isEqualTo(InvestigationStatus.FAILED);
            assertThat(investigation.getFailureReason()).isEqualTo("Rate limited by the model provider");
            assertThat(investigation.getDurationMs()).isNotNull();
            assertThat(investigation.getRootCause()).isNull();
        }

        /** It never started, so there is no meaningful duration. */
        @Test
        void fail_beforeStarting_hasNoDuration() {
            Investigation investigation = storedInvestigation();

            service.fail(INVESTIGATION_ID, "Missing API key");

            assertThat(investigation.getStatus()).isEqualTo(InvestigationStatus.FAILED);
            assertThat(investigation.getCompletedAt()).isNotNull();
            assertThat(investigation.getDurationMs()).isNull();
        }

        @Test
        void complete_withoutStarting_throwsConflictAndChangesNothing() {
            Investigation investigation = storedInvestigation();

            assertThatThrownBy(() -> service.complete(INVESTIGATION_ID, "a guess"))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Cannot move investigation from PENDING to COMPLETED");
            assertThat(investigation.getStatus()).isEqualTo(InvestigationStatus.PENDING);
            assertThat(investigation.getRootCause()).isNull();
        }

        @Test
        void finishedInvestigation_cannotChangeAgain() {
            storedInvestigation();
            service.start(INVESTIGATION_ID);
            service.complete(INVESTIGATION_ID, "Payment provider timeouts");

            assertThatThrownBy(() -> service.fail(INVESTIGATION_ID, "late failure"))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Cannot move investigation from COMPLETED to FAILED");
            assertThatThrownBy(() -> service.start(INVESTIGATION_ID))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Cannot move investigation from COMPLETED to RUNNING");
        }

        @Test
        void start_unknownInvestigation_throwsNotFound() {
            when(investigationRepository.findById(INVESTIGATION_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.start(INVESTIGATION_ID))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Investigation not found: " + INVESTIGATION_ID);
        }

        @Test
        void recordToolExecution_savesWhatTheAgentAskedAndGot() {
            Investigation investigation = storedInvestigation();

            service.recordToolExecution(INVESTIGATION_ID, new ToolCall("logs", "search_logs", "{\"service\":\"shop\"}",
                ToolExecutionStatus.SUCCEEDED, "3 matching lines", null, 87L));

            ArgumentCaptor<ToolExecution> saved = ArgumentCaptor.forClass(ToolExecution.class);
            verify(toolExecutionRepository).save(saved.capture());
            assertThat(saved.getValue().getInvestigation()).isSameAs(investigation);
            assertThat(saved.getValue().getToolName()).isEqualTo("search_logs");
            assertThat(saved.getValue().getInput()).isEqualTo("{\"service\":\"shop\"}");
            assertThat(saved.getValue().getResult()).isEqualTo("3 matching lines");
            assertThat(saved.getValue().getDurationMs()).isEqualTo(87L);
            assertThat(saved.getValue().getServer()).isEqualTo("logs");
            assertThat(saved.getValue().getStatus()).isEqualTo(ToolExecutionStatus.SUCCEEDED);
            assertThat(saved.getValue().getError()).isNull();
        }
    }
}
