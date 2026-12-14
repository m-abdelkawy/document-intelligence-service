# ADR 0001: Document Persistence, State Machine, and Optimistic Locking

- **Status:** Accepted
- **Date:** 2026-12-14
- **Branch / Issue:** `feat/2-document-domain-persistence` (Issue #2)

## Context
The Document Intelligence Service ingests files and tracks them through asynchronous processing stages (`UPLOADED`, `PROCESSING`, `PROCESSED`, `FAILED`). Multiple application threads and background workers will read and update document state concurrently. We need strong data integrity at both the JVM and database layers, predictable B-tree index performance, and realistic automated tests without relying on in-memory database fakes.

## Decisions
1. **Flyway Migrations + `ddl-auto=validate`:** All schema changes are versioned in SQL (`src/main/resources/db/migration/V1__create_documents_table.sql`). Hibernate never mutates schema; it validates entity mappings against PostgreSQL on startup.
2. **Encapsulated Domain State Machine:** `Document` exposes no public setters for `status` or `failureReason`. State changes occur exclusively through domain methods (`markProcessing`, `markProcessed`, `markFailed`, `retry`), mirroring PostgreSQL `CHECK` constraints in memory.
3. **Application-Generated UUIDv7 Primary Keys:** Hibernate generates time-ordered UUIDv7 identifiers before `INSERT`, avoiding random UUIDv4 B-tree page fragmentation while keeping IDs globally unique and non-enumerable.
4. **Optimistic Locking via `@Version`:** A `BIGINT version` column prevents lost updates when concurrent workers claim or update the same document row.
5. **Testcontainers (`postgres:18`) over H2:** Integration tests run against an ephemeral PostgreSQL 18 container wired via `@ServiceConnection` so `TIMESTAMPTZ`, `UUID`, and PostgreSQL `CHECK` constraints are tested against the exact production engine.

## Alternatives Considered
- **Anemic Entity with Public Setters:** Rejected because callers could set `status = PROCESSED` while leaving `failureReason` populated, deferring invariant failures until transaction commit.
- **Pessimistic Row Locking (`SELECT ... FOR UPDATE`):** Deferred because optimistic locking avoids holding row locks across transactions under low-to-moderate contention; can be revisited (`FOR UPDATE SKIP LOCKED`) if high-contention worker polling requires it.
- **In-Memory H2 for Repository Tests:** Rejected because H2 diverges from PostgreSQL on `TIMESTAMPTZ` handling, native `UUID` types, and constraint behavior.

## Consequences
- **Positive:** Domain invariants are enforced twice (JVM + PostgreSQL); concurrent updates fail fast with `OptimisticLockingFailureException`; test suite executes real Flyway migrations on PostgreSQL 18.
- **Tradeoffs:** Callers handling concurrent document claims must catch `OptimisticLockingFailureException` and skip or retry; running repository integration tests requires a local/CI Docker daemon.