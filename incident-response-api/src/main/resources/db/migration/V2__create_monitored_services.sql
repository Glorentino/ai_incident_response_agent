CREATE TABLE monitored_services (
    id           UUID PRIMARY KEY,
    name         VARCHAR(255) NOT NULL,
    environment  VARCHAR(50)  NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL,
    updated_at   TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uq_monitored_services_name_env UNIQUE (name, environment)
);