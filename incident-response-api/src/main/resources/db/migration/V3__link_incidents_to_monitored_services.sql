-- Replaces the free-text service name with a reference to a registered service.
-- Adding a NOT NULL column without a default only works while incidents is empty.
ALTER TABLE incidents DROP COLUMN service;

ALTER TABLE incidents
    ADD COLUMN service_id UUID NOT NULL REFERENCES monitored_services (id);

CREATE INDEX idx_incidents_service_id ON incidents (service_id);
