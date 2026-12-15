CREATE TABLE users (
    id          UUID PRIMARY KEY,
    first_name  VARCHAR(100) NOT NULL,
    last_name   VARCHAR(100) NOT NULL,
    email       VARCHAR(255) NOT NULL UNIQUE,
    role        VARCHAR(50)  NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL,
    updated_at  TIMESTAMPTZ  NOT NULL
);

CREATE TABLE incidents (
    id          UUID PRIMARY KEY,
    user_id     UUID         NOT NULL REFERENCES users (id),
    service     VARCHAR(255) NOT NULL,
    severity    VARCHAR(50)  NOT NULL,
    status      VARCHAR(50)  NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL,
    updated_at  TIMESTAMPTZ  NOT NULL
);
CREATE INDEX idx_incidents_user_id ON incidents (user_id);

CREATE TABLE investigations (
    id           UUID PRIMARY KEY,
    incident_id  UUID        NOT NULL REFERENCES incidents (id) ON DELETE CASCADE,
    root_cause   TEXT,
    status       VARCHAR(50) NOT NULL,
    duration_ms  BIGINT,
    created_at   TIMESTAMPTZ NOT NULL,
    updated_at   TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_investigations_incident_id ON investigations (incident_id);

CREATE TABLE tool_executions (
    id                UUID PRIMARY KEY,
    investigation_id  UUID         NOT NULL REFERENCES investigations (id) ON DELETE CASCADE,
    tool_name         VARCHAR(255) NOT NULL,
    result            TEXT,
    duration_ms       BIGINT,
    created_at        TIMESTAMPTZ  NOT NULL,
    updated_at        TIMESTAMPTZ  NOT NULL
);
CREATE INDEX idx_tool_executions_investigation_id ON tool_executions (investigation_id);
