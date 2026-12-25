# AI Incident Response Agent

An incident management platform paired with a simulated production shop that can be pushed into realistic failures.

**Status: Phase 1 of 4 complete.** Phase 1 covers incident tracking, the failure simulator and a fully containerized stack. Later phases add an AI agent that investigates incidents using only the shop's logs and metrics, the same evidence a human on call would have.

## Architecture

```mermaid
flowchart LR
    Browser -->|":3000"| Frontend["frontend<br/>nginx + React"]
    Frontend -->|"/api"| API["api<br/>Spring Boot"]
    API --> DB1[("postgres<br/>incidents")]
    Traffic["customers / curl"] -->|":8081"| Shop["shop<br/>Spring Boot"]
    Shop --> DB2[("simulator-postgres<br/>orders, inventory")]
    Operator -.->|":9081 scenarios"| Shop
```

| Service | Tech | Port | Role |
|---|---|---|---|
| `frontend` | React, TypeScript, Vite, TanStack Query, served by nginx | 3000 | Dashboard: overview, incident list with filters, details, creation form |
| `api` | Java 21, Spring Boot, JPA, Flyway | 8080 | Incident management REST API |
| `postgres` | PostgreSQL 17 | 5434 | Incidents, users, monitored services |
| `shop` | Java 21, Spring Boot, Micrometer | 8081, 9081 | A small online shop (inventory, orders, payments) that emits structured JSON logs and Prometheus metrics, and can be switched into failure modes |
| `simulator-postgres` | PostgreSQL 17 | 5435 | The shop's data |

All ports are bound to `127.0.0.1`, so nothing is reachable from other machines.

## Quick start

Requires Docker.

```bash
git clone https://github.com/Glorentino/ai_incident_response_agent.git
cd ai_incident_response_agent
cp .env.example .env
docker compose up --build -d
docker compose ps
```

Wait until `api` and `shop` show `(healthy)`, then open:

| URL | What |
|---|---|
| http://localhost:3000 | Dashboard |
| http://localhost:8080/api/incidents | Incident API |
| http://localhost:8081/api/inventory/KEYBOARD-01 | Shop |
| http://localhost:9081/actuator/scenarios | Scenario switch |
| http://localhost:9081/actuator/prometheus | Shop metrics |

Three demo users are created on first start. The dashboard needs at least one monitored service before you can report an incident:

```bash
curl -X POST localhost:8080/api/monitored_services -H 'Content-Type: application/json' -d '{"name":"checkout-service","environment":"PRODUCTION"}'
```

`docker compose down` stops everything and keeps the data. `docker compose down -v` also deletes it.

## Incident API

| Method | Path | Notes |
|---|---|---|
| `GET` | `/api/incidents` | Filters: `status`, `severity`, `serviceId`. Paged: `page`, `size`, `sort` |
| `POST` | `/api/incidents` | `userId`, `serviceId`, `title`, `severity` required; `description` optional |
| `GET` | `/api/incidents/{id}` | |
| `PATCH` | `/api/incidents/{id}` | Partial update. Status changes must follow the lifecycle below, otherwise `409` |
| `GET` / `POST` | `/api/monitored_services` | |
| `GET` | `/api/users` | Names and roles only; emails are never exposed |

Incident lifecycle: `OPEN → INVESTIGATING → RESOLVED → CLOSED`, and a resolved incident can be reopened to `INVESTIGATING`.

Errors use the RFC 9457 problem format. Validation errors list the failing fields:

```json
{ "status": 400, "detail": "Validation failed", "errors": { "title": "must not be blank" } }
```

## Failure scenarios

The shop can be pushed into four failures through its management port:

```bash
curl -X POST localhost:9081/actuator/scenarios/payment-outage
curl -X POST localhost:8081/api/orders -H 'Content-Type: application/json' -d '{"sku":"KEYBOARD-01","quantity":1}'
docker compose logs shop --since 2m
curl -X DELETE localhost:9081/actuator/scenarios
```

That starts a scenario, places an order, shows the logs, then resets everything. The other scenarios are `faulty-deployment`, `db-exhaustion` and `api-latency`.

What each one leaves behind, verified against the containerized stack:

| Scenario | Symptom | Logs | Metrics |
|---|---|---|---|
| `payment-outage` | Orders return `503` after 3 s | `ERROR Payment provider error` (timed out after 3000 ms), then `WARN Order payment failed` | `payment_provider_seconds_count{status="ERROR"}`, `orders_placed_total{status="PAYMENT_FAILED"}` |
| `faulty-deployment` | Release 1.4.1: `MONITOR-01` orders return `500`, other products work | `INFO Deployment completed` (1.4.1), then `NullPointerException` stack traces | `http_server_requests_seconds_count{exception="NullPointerException"}`. `/actuator/info` shows the release |
| `db-exhaustion` | Every request returns `500` after 2 s | HikariCP `Connection is not available` warnings and errors | `hikaricp_connections_active` at the maximum, `hikaricp_connections_timeout_total` rising. Docker marks the shop unhealthy |
| `api-latency` | Each product query takes 1.5 s longer (inventory lookups about 1.5 s, orders about 3 s); requests still succeed | Nothing unusual | `http_server_requests_seconds_max` / `_sum` jump |

Failed payments release the reserved stock again, so no scenario leaves inventory in a wrong state.

The scenario switch has no authentication. That is acceptable only because the port is bound to `127.0.0.1`.

### What this means for the AI agent (Phase 2)

- **Latency is invisible in the logs.** Every request succeeds, so only the metrics show it. The agent needs both Loki and Prometheus.
- **`hikaricp_connections_pending` is unreliable for detection.** It is a snapshot that is only non-zero during each 2-second wait, so a periodic scrape usually misses it. `active == max` and the `timeout_total` counter are dependable.

## Design decisions

- **The failure switch is hidden from the evidence.** Scenarios live on the management port, and the words "scenario" or the scenario package never appear in the shop's logs or stack traces. The agent has to diagnose from symptoms, not read the answer.
- **Compensation instead of one long transaction.** An order reserves stock and commits before calling the payment provider, so a slow provider never holds a database connection. If payment fails, a separate transaction releases the stock.
- **The backend enforces the incident lifecycle; the frontend only guides.** The UI shows only valid next steps, but the API still rejects invalid transitions with `409`, which covers stale tabs and direct API calls.
- **Filters live in the URL.** Back, refresh and shareable links work, and the overview cards link straight to a filtered list.
- **Overview counts reuse the list endpoint** with `size=1` and read `totalElements`, so no new endpoint is needed. At scale this would become one aggregate endpoint with a `GROUP BY`.
- **One origin everywhere.** Vite in development and nginx in Docker both proxy `/api`, so there is no CORS configuration and the frontend code is identical in both.
- **Schema changes are versioned SQL.** Flyway owns the schema and Hibernate runs with `ddl-auto: validate`, so the entities are checked against the database instead of changing it.
- **Healthchecks gate startup.** "Started" is not "ready": the apps wait for Postgres to accept connections, and the frontend waits for the API. An outage is flagged after three failed checks (about 30 s).
- **Configuration comes from the environment.** The same `application.yaml` runs locally and in Docker; Compose overrides the datasource URL with the container hostname.

## Local development

Run one app outside Docker while keeping the rest of the stack, for example the API:

```bash
docker compose stop api
cd incident-response-api
./mvnw spring-boot:run
```

The apps read `DB_USERNAME` and `DB_PASSWORD` from the root `.env` file and connect to the databases on ports 5434 and 5435. For the frontend:

```bash
cd frontend
npm install
npm run dev
```

It runs on http://localhost:5173 and proxies `/api` to port 8080.

### Tests

```bash
cd incident-response-api
./mvnw test
```

The same command works in `simulator/`. Integration tests run against a real PostgreSQL started by Testcontainers, so Docker must be running. The frontend is type-checked and linted with `npm run build` and `npm run lint`.

## Project structure

```
incident-response-api/   Incident management API (Spring Boot)
simulator/               The shop and its failure scenarios (Spring Boot)
frontend/                Dashboard (React) and its nginx config
docker-compose.yml       The full stack
```

## Roadmap

- **Phase 1: core platform** (complete). Incident API, failure simulator, dashboard, Docker Compose.
- **Phase 2: AI investigation.** Prometheus and Loki collect the shop's telemetry; a Spring AI agent investigates incidents through MCP tools for logs, metrics and code.
- **Phase 3: asynchronous work.** RabbitMQ and a separate investigation worker, plus Grafana dashboards.
- **Phase 4: deployment.** AWS EC2, GitHub Actions CI, and an evaluation of the agent's diagnoses.
