# Architecture

LeaveDesk is a modular monolith: one Spring Boot 4.1 (Java 21) application that serves a REST API under `/api` and
the compiled React single-page app from the same origin, backed by PostgreSQL 18.

```
Browser ──HTTPS──▶ Render edge (TLS) ──▶ Spring Boot (one container)
                                          ├── /api/**      REST controllers → services → repositories
                                          ├── /actuator/** health probes
                                          └── /**          React build (index.html fallback for client routes)
                                                   │
                                                   ▼
                                          PostgreSQL 18 (Flyway-managed schema, Spring Session tables)
```

## Backend conventions

Every contributor follows these rules; reviews reject code that does not.

**Packages.** Code is grouped by feature under `com.leavedesk.<feature>`. Inside a feature use `api` (controllers,
request/response records, mappers), `service`, `domain` (entities, enums, policy objects) and `repo` sub-packages
once the feature has more than a handful of classes. Shared code lives only in `common` (`error`, `web`, `time`,
`security`, `config`, `testsupport`).

**Entities never leave the service layer.** Controllers accept and return Java records. Validation uses Jakarta
Bean Validation on request records with clear English messages (`"Enter a start date."`).

**Errors.** Throw `ApiException` with an `ErrorCode` (`ApiException.notFound("Leave request")`,
`ApiException.rule("…")`, `new ApiException(ErrorCode.INSUFFICIENT_BALANCE)`). Never return error bodies by hand.
`GlobalExceptionHandler` turns database constraint violations into the right code; add a constraint name there when a
new constraint needs a specific message.

**Authorisation is always on the server.**
- Role/permission checks: `@PreAuthorize("hasAuthority('LEAVE_APPROVE_HR')")` using the `Permission` enum names.
- Object checks ("whose record?"): `AccessPolicy` (`requireViewLeaveOf`, `isManagerOf`, …). Managers see direct
  reports only. Add new object-level rules to `AccessPolicy`, not inline in controllers.
- The signed-in user is `@AuthenticationPrincipal AuthenticatedUser`; services that are not given it use
  `CurrentUser.get()`.

**Time.** Never call `LocalDate.now()`, `Instant.now()` or the JVM time zone in business logic. Use `OrgTime`
(`now()`, `today()`, `dateOf(instant)`, `zone()`), which follows the injectable `Clock`. Tests move time with
`SettableClock`.

**Money-like numbers.** Leave amounts are `BigDecimal` with scale 2 (`NUMERIC(6,2)` in the database). No `double`.

**Transactions and concurrency.**
- Service methods that change data are `@Transactional`; read methods use `@Transactional(readOnly = true)`.
- Balance changes lock rows in a fixed order — leave request first, then balance (`SELECT … FOR UPDATE` /
  `@Lock(PESSIMISTIC_WRITE)`) — re-check state after locking, and write exactly one ledger row per change.
- Client-visible edits carry the entity `version`; a stale version yields 409 `STALE_VERSION`.
- Idempotent inserts use `INSERT … ON CONFLICT DO NOTHING` and check the row count instead of catching exceptions
  (a failed insert aborts a PostgreSQL transaction).

**Pagination.** List endpoints take `PageQuery` (`page`, `size`, `sort`) and a whitelist of sortable fields, and
return `PageResponse`. Filters are explicit request parameters. No endpoint returns an unbounded list of a growing
table.

**Avoid N+1 queries.** Use fetch joins or `@EntityGraph` for list views; integration tests assert query counts for
list endpoints with Hibernate statistics.

**Audit and notifications.**
- `AuditService.record(category, action, entityType, id, summary, before, after)` for every sensitive change, in the
  same transaction. Never put secrets in `before`/`after`.
- `NotificationService.notify(userId, type, title, body, link, dedupeKey)`; the dedupe key makes delivery
  idempotent (`leave:42:APPROVED:user:7`).

**Cross-module reactions** use synchronous Spring events published inside the transaction
(`EmployeeEvents.Deactivated`, `EmployeeEvents.ManagerChanged`), so modules do not call each other's internals.

**Database changes.** Flyway migrations only (`ddl-auto=none`). The baseline (V1–V3) is owned by the lead. Feature
work that needs schema changes adds a migration in its assigned range and never edits an applied migration.

**Code style.** Small classes and methods, constructor injection, records for data, enums with behaviour for state.
Comments explain business decisions and non-obvious logic only. No dead code, no TODOs, no commented-out code,
no `System.out`, no suppressed warnings without a reason.

## Testing conventions

- Unit tests (`*Test`) for pure logic with fixed clocks; integration tests (`*IT`) extend `IntegrationTest`, which
  gives a freshly reset PostgreSQL database, MockMvc, `TestData` builders, `as(person)` authentication and a real
  `csrf()` helper. Do not use Spring Security's `csrf()` test helper.
- Tag every test with the requirement IDs it proves: `@Tag("REQ-LV-03")` (see TEST_PLAN.md).
- Test failure paths, boundaries, authorisation (wrong role, wrong person, wrong team) and concurrency, not just
  the happy path. Never weaken an assertion to make a test pass.
- The JaCoCo gate requires 85 % line and branch coverage for `auth`, `common.security`, `leave.*`, `attendance.*`
  and `report`.
