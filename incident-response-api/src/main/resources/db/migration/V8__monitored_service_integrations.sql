ALTER TABLE monitored_services ADD COLUMN log_service       VARCHAR(100);
ALTER TABLE monitored_services ADD COLUMN metrics_job       VARCHAR(100);
ALTER TABLE monitored_services ADD COLUMN github_repository VARCHAR(140);

INSERT INTO monitored_services (id, name, environment, log_service, metrics_job, github_repository, created_at, updated_at)
VALUES (gen_random_uuid(), 'shop', 'PRODUCTION', 'shop', 'shop', 'Glorentino/shop-service', now(), now())
ON CONFLICT (name, environment) DO NOTHING;
