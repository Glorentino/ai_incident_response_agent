-- Demo users so the incident form has reporters to choose from on a fresh database.
-- This SQL bypasses Hibernate, so the database must supply id and timestamps (no DEFAULTs in V1).
INSERT INTO users (id, first_name, last_name, email, role, created_at, updated_at) VALUES
    (gen_random_uuid(), 'Ada',   'Lovelace', 'ada.lovelace@example.com', 'ADMIN',    now(), now()),
    (gen_random_uuid(), 'Alan',  'Turing',   'alan.turing@example.com',  'EMPLOYEE', now(), now()),
    (gen_random_uuid(), 'Grace', 'Hopper',   'grace.hopper@example.com', 'EMPLOYEE', now(), now());
