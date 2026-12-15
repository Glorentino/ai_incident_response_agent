package com.incidentresponse.api.tool_executions;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ToolExecutionRepository extends JpaRepository<ToolExecution, UUID> {

}
