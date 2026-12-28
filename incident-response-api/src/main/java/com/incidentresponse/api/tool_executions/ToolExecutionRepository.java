package com.incidentresponse.api.tool_executions;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ToolExecutionRepository extends JpaRepository<ToolExecution, UUID> {
    List<ToolExecution> findByInvestigationIdOrderByCreatedAtAsc(UUID investigationId);
}
