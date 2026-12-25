-- Investigation lifecycle: when it ran, and why it failed
ALTER TABLE investigations ADD COLUMN started_at TIMESTAMPTZ;
ALTER TABLE investigations ADD COLUMN completed_at TIMESTAMPTZ;
ALTER TABLE investigations ADD COLUMN failure_reason TEXT;

-- Rename statuses from the old generic enum (no rows exist today, but a migration shouldn't assume that)
UPDATE investigations SET status = CASE status
    WHEN 'NOT_STARTED' THEN 'PENDING'
    WHEN 'IN_PROGRESS' THEN 'RUNNING'
    WHEN 'COMPLETE'    THEN 'COMPLETED'
    ELSE status
END;

-- At most one active investigation per incident; finished ones are unlimited
CREATE UNIQUE INDEX uq_investigations_one_active_per_incident
    ON investigations (incident_id)
    WHERE status IN ('PENDING', 'RUNNING');

-- What the agent asked each tool, not just what the tool returned
ALTER TABLE tool_executions ADD COLUMN input TEXT;
