# System Architecture

> **Living Document:** Updated incrementally as new domain, API, processing, and observability layers are implemented.

---

## 1. Current System Overview (Increment 1 — Foundation & Persistence)

At this stage, the system consists of the local runtime topology, secret isolation boundaries, and the initial PostgreSQL schema managed via Flyway.

```text
Ubuntu Host ()
├── Local JVM (./mvnw spring-boot:run -Dspring-boot.run.profiles=local)
│     ├── Reads: application.properties + application-local.properties
│     └── Connects via: localhost:5433 ──(Docker Host Port Mapping)──┐
│                                                                   │
├── Host Secrets (./secrets/postgres_password.txt — gitignored)     │
│     └── Mounted read-only to /run/secrets/postgres_password       │
│                                                                   ▼
└── Docker Compose Network: document-intelligence-service_default
      ├── Service: app (Spring Boot 4.1.1 / Java 25)
      │     ├── Config: SPRING_CONFIG_IMPORT=optional:configtree:/run/secrets/
      │     └── Connects via: postgres:5432 (Docker Internal DNS)
      │
      └── Service: postgres (PostgreSQL 18)
            ├── Port: 5432 (internal) -> 5433 (host)
            ├── Storage: Named volume `pgdata` -> /var/lib/postgresql
            └── Schema: Managed by Flyway (`V1__create_documents_table.sql`)
```

---

## 2. Core Components & Responsibilities

### Runtime & Container Orchestration (`compose.yaml`, `Dockerfile`)
* **`postgres` Service (`postgres:18`):** Hosts the `document_intelligence` database. Data persists across container restarts via the named Docker volume `pgdata`. Healthchecked with `pg_isready`.
* **`app` Service (Java 25 + Spring Boot 4.1.1):** Built via a multi-stage `Dockerfile` (Maven build stage $\rightarrow$ lightweight JRE runtime stage running as a non-root user). Waits for `postgres` to report `service_healthy` before booting.

### Network & Environment Resolution
* **Container-to-Container (`application.properties`):** Uses Docker's embedded DNS (`jdbc:postgresql://postgres:5432/document_intelligence`) over the private bridge network.
* **Host-to-Container (`application-local.properties`):** Activated via `-Dspring-boot.run.profiles=local` to connect from the host machine to the mapped port (`jdbc:postgresql://localhost:5433/document_intelligence`).

### Secret Management (`secrets/`)
* Local secrets live in `./secrets/` (excluded via `.gitignore`) and are never baked into container images or passed as plain-text environment variables.
* Docker Compose mounts `./secrets/postgres_password.txt` read-only at `/run/secrets/postgres_password`:
  * **PostgreSQL** reads it via `POSTGRES_PASSWORD_FILE`.
  * **Spring Boot** reads it via `SPRING_CONFIG_IMPORT=optional:configtree:/run/secrets/`, binding the filename `postgres_password` directly to `${postgres_password}`.

### Database Schema & Migrations (`src/main/resources/db/migration/`)
* **Flyway** owns schema evolution (`spring.jpa.hibernate.ddl-auto=validate` ensures Hibernate verifies the schema without modifying it).
* **`V1__create_documents_table.sql`:** Establishes the `documents` table (`UUID` primary key, file metadata, `status` lifecycle state, `failure_reason`, `version` for optimistic locking, and UTC timestamps) alongside database-level `CHECK` constraints and a composite index on `(status, created_at DESC)`.

---

## 3. Planned Evolution (Upcoming Increments)

* **Domain & Repository Layer (Next):** `DocumentStatus` enum, encapsulated `Document` JPA entity with state-transition invariants, and `DocumentRepository`.
* **Storage & Ingestion API:** Object/file storage abstraction and REST endpoints for document upload and status retrieval.
* **Async Processing Pipeline:** Background worker transitions (`UPLOADED` $\rightarrow$ `PROCESSING` $\rightarrow$ `PROCESSED` / `FAILED`) and text/metadata extraction.

---
## Stage 2: Document Domain Model & Concurrency Control

### Lifecycle State Machine
`Document` encapsulates its state transitions so invalid lifecycle jumps fail in memory before reaching PostgreSQL:

`UPLOADED` ──(`markProcessing()`)──► `PROCESSING` ──(`markProcessed()`)──► `PROCESSED`
│    ▲
(`markFailed()`)    │ (`retry()` — clears `failure_reason`)
▼    │
`FAILED`

### Persistence & Concurrency Design
- **Primary Keys:** Application-generated RFC 9562 **UUIDv7** (`@UuidGenerator(style = UuidGenerator.Style.VERSION_7)`), preserving sequential B-tree index locality on `documents_pkey` without exposing sequential integers.
- **Optimistic Locking:** `@Version` mapped to `documents.version` (`BIGINT`). Concurrent workers attempting to claim or mutate the same document execute `WHERE id = ? AND version = ?`; the losing transaction fails with `OptimisticLockingFailureException` instead of silently overwriting state.
- **Schema Governance:** Flyway (`V1__create_documents_table.sql`) owns all DDL; Hibernate runs with `ddl-auto=validate` and `open-in-view=false`.
- **Verification Strategy:** Pure JUnit 5 unit tests (`DocumentTest`) verify state transitions in milliseconds, while `@DataJpaTest` backed by **Testcontainers (`postgres:18`)** verifies Flyway migrations, `CHECK` constraints, optimistic locking conflicts, and composite-index pagination (`idx_documents_status_created_at`).