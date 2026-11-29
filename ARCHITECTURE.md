# Architecture

LeaveDesk is a modular monolith: one Spring Boot 4.1 (Java 21) application that serves a REST API under `/api` and
the compiled React single-page app from the same origin, backed by PostgreSQL (Supabase in production).

```
Browser ──HTTPS──▶ Render edge (TLS) ──▶ Spring Boot (one container)
                                          ├── /api/**      REST controllers → services → repositories
                                          ├── /actuator/** health probes
                                          └── /**          React build (index.html fallback for client routes)
                                                   │
                                                   ▼
                                          PostgreSQL (Flyway-managed schema, Spring Session tables)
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

## Modules

| Module | Packages | Responsibility |
|---|---|---|
| Identity | `auth`, `user`, `common.security` | Sign-in, sessions, passwords and reset links, roles and permissions, rate limiting |
| People | `employee`, `department`, `schedule`, `settings`, `search` | Employee records, directory, departments, work schedules, organisation settings, global search |
| Leave | `leave.type`, `leave.policy`, `leave.balance`, `leave.request`, `leave.workflow`, `leave.compoff` | Leave types and policies, ledger-backed balances, the approval workflow, comp-off |
| Calendar | `holiday`, `calendar` | Holidays (with re-quoting of affected leave) and the month calendar |
| Attendance | `attendance.record`, `attendance.correction` | Check-in/out, derived daily statuses, team view, HR edits, corrections |
| Insight | `report`, `dashboard` | Nine reports (JSON, CSV, PDF) and the four role dashboards |
| Platform | `audit`, `notification`, `common.*`, `demo` | Audit trail, notifications, errors, paging, time, demo data |

## Entity relationships

```mermaid
erDiagram
    APP_USER ||--|| EMPLOYEE : "is"
    APP_USER ||--o{ USER_ROLE : has
    ROLE ||--o{ USER_ROLE : "granted as"
    ROLE ||--o{ ROLE_PERMISSION : grants
    PERMISSION ||--o{ ROLE_PERMISSION : "granted by"
    DEPARTMENT ||--o{ EMPLOYEE : employs
    EMPLOYEE |o--o{ EMPLOYEE : manages
    EMPLOYEE |o--o| DEPARTMENT : heads
    WORK_SCHEDULE ||--o{ EMPLOYEE : "works to"
    LEAVE_POLICY ||--o{ EMPLOYEE : "applies to"
    LEAVE_POLICY ||--o{ LEAVE_POLICY_RULE : "has rules"
    LEAVE_TYPE ||--o{ LEAVE_POLICY_RULE : "configured by"
    EMPLOYEE ||--o{ LEAVE_BALANCE : holds
    LEAVE_TYPE ||--o{ LEAVE_BALANCE : "per type"
    LEAVE_BALANCE ||--o{ LEAVE_LEDGER : "explained by"
    EMPLOYEE ||--o{ LEAVE_REQUEST : submits
    LEAVE_TYPE ||--o{ LEAVE_REQUEST : "of type"
    LEAVE_REQUEST ||--o{ LEAVE_APPROVAL : "history"
    LEAVE_REQUEST |o--o{ LEAVE_LEDGER : "moves"
    EMPLOYEE ||--o{ ATTENDANCE_RECORD : records
    EMPLOYEE ||--o{ ATTENDANCE_CORRECTION : requests
    ATTENDANCE_RECORD ||--o{ COMP_OFF_REQUEST : "earns"
    APP_USER ||--o{ NOTIFICATION : receives
    APP_USER |o--o{ AUDIT_LOG : "acts in"
    APP_USER ||--o{ PASSWORD_RESET_TOKEN : "resets with"

    LEAVE_BALANCE {
        bigint employee_id FK
        bigint leave_type_id FK
        smallint year
        boolean capped
        numeric allocated
        numeric carried
        numeric adjusted
        numeric used
        numeric pending
    }
    LEAVE_REQUEST {
        bigint employee_id FK
        bigint leave_type_id FK
        date start_date
        date end_date
        varchar session
        numeric days
        varchar status
        tsrange period "generated, exclusion constraint"
        int version
    }
    ATTENDANCE_RECORD {
        bigint employee_id FK
        date work_date "unique per employee"
        timestamptz check_in_at
        timestamptz check_out_at
        varchar status
        boolean late
        boolean early_departure
        varchar source
    }
```

Integrity is enforced in the database as well as in code: unique employee codes and emails (case-insensitive),
`ck_leave_balance_available` (a capped balance can never go negative), the `ex_leave_request_overlap` exclusion
constraint over the generated `tsrange` (no overlapping active leave, while morning and afternoon halves of one day
may coexist), one attendance record per employee per day, one pending correction per day, and idempotency keys on
ledger entries and notifications. Every foreign key is indexed; a schema test enforces it.

## Leave request states

```mermaid
stateDiagram-v2
    [*] --> PENDING_MANAGER : SUBMIT (reserve days)
    PENDING_MANAGER --> PENDING_HR : MANAGER_APPROVE
    PENDING_MANAGER --> REJECTED_BY_MANAGER : MANAGER_REJECT (release)
    PENDING_HR --> APPROVED : HR_APPROVE (release + deduct)
    PENDING_HR --> REJECTED_BY_HR : HR_REJECT (release)
    PENDING_MANAGER --> CANCELLED : CANCEL (release)
    PENDING_HR --> CANCELLED : CANCEL (release)
    APPROVED --> CANCELLED : CANCEL before start (reverse)
    APPROVED --> APPROVED : CURTAIL by HR (reverse unused days)
    PENDING_MANAGER --> PENDING_MANAGER : REQUOTE (holiday change)
    PENDING_HR --> PENDING_HR : REQUOTE
    APPROVED --> APPROVED : REQUOTE
    REJECTED_BY_MANAGER --> [*]
    REJECTED_BY_HR --> [*]
    CANCELLED --> [*]
```

`LeaveTransitions` holds this table as an `EnumMap<LeaveAction, EnumMap<LeaveStatus, LeaveStatus>>`; any other
combination is refused with `409 INVALID_TRANSITION`. `LeaveWorkflow` is the only class that changes a status. For
each action it locks the request, then the balance, re-checks the state, posts exactly one ledger change through
`LedgerPoster`, records a `leave_approval` row and an audit entry, and sends notifications.

## Key classes

```mermaid
classDiagram
    direction LR
    class LeaveWorkflow {
        +submit(actor, SubmitRequest) long
        +approve(actor, id, version, remarks)
        +reject(actor, id, version, remarks)
        +cancel(actor, id, version, remarks)
        +curtail(actor, id, version, newEndDate, remarks)
        +requoteForHoliday(date, change)
        +cancelForDeactivation(employeeId)
    }
    class LeaveTransitions {
        <<utility>>
        +initial() LeaveStatus
        +allowed(action, from) boolean
        +next(action, from) LeaveStatus
    }
    class ReviewAuthority {
        +resolve(actor, request) ActingRole
        +canReviewNow(actor, request) boolean
    }
    class SubmissionRules {
        <<utility>>
        +check(Facts) List~Problem~
    }
    class LeaveDuration {
        <<record>>
        +of(start, end, session, schedule, holidays) LeaveDuration
        +days() BigDecimal
    }
    class LedgerPoster {
        +post(balance, LedgerEntryType, amount, requestId, actor, key) Posting
    }
    class EntitlementService {
        +refresh(employeeId, year, types) List~Balance~
        +lockFor(employeeId, type, year) Balance
    }
    class LeaveRequest {
        -LeaveStatus status
        -int version
        +moveTo(next, at)
        +cancellableOn(today) boolean
    }
    class AttendanceRules {
        <<utility>>
        +assess(WorkDay, checkIn, checkOut) Assessment
        +isLate(WorkDay, checkIn) boolean
    }
    class AttendanceHistoryService {
        +month(employeeId, YearMonth) AttendanceMonth
        +range(people, from, to) List~AttendanceHistory~
    }
    class AccessPolicy {
        +canViewEmployee(user, id) boolean
        +isManagerOf(user, id) boolean
    }
    class ReportService {
        +generate(user, ReportType, Criteria) ReportResult
    }
    class AttendanceReports
    LeaveWorkflow --> LeaveTransitions
    LeaveWorkflow --> ReviewAuthority
    LeaveWorkflow --> SubmissionRules
    LeaveWorkflow --> LeaveDuration
    LeaveWorkflow --> LedgerPoster
    LeaveWorkflow --> EntitlementService
    LeaveWorkflow --> LeaveRequest
    AttendanceHistoryService --> AttendanceRules
    ReportService --> AttendanceReports
    ReportService --> AccessPolicy
    AttendanceReports --> AttendanceHistoryService
```

## Use cases

```mermaid
flowchart LR
    E((Employee)) --- U1[Check in and out]
    E --- U2[Apply for and cancel leave]
    E --- U3[View balances, calendar, holidays]
    E --- U4[Request attendance corrections and comp-off]
    E --- U5[Download own reports]
    M((Manager)) --- U6[Review team leave]
    M --- U7[View team attendance and calendar]
    M --- U8[Run team reports]
    H((HR)) --- U9[Final leave approval]
    H --- U10[Manage policies, holidays, balances]
    H --- U11[Approve corrections and comp-off]
    H --- U12[Organisation reports and audit]
    A((Administrator)) --- U13[Manage users, roles, departments]
    A --- U14[Organisation settings and schedules]
    A --- U15[Full audit log]
    M -. also .-> E
    H -. also .-> E
    A -. also .-> E
```

## Deployment

```mermaid
flowchart LR
    B[Browser] -- HTTPS --> CF[Render edge<br/>TLS, Cloudflare]
    CF -- HTTP, True-Client-IP --> W
    subgraph Render [Render, Singapore]
        W[Web service: Docker<br/>Java 21, Spring Boot, SPA<br/>0.5 CPU, 512 MB]
    end
    subgraph Supabase [Supabase, Tokyo]
        D[(PostgreSQL 17<br/>session pooler)]
    end
    W -- JDBC over TLS, pool of 5 --> D
    GH[GitHub: main] -- CI passes, auto deploy --> W
```

## Request flow

```mermaid
sequenceDiagram
    participant UI as React app
    participant SEC as Security filters
    participant C as Controller
    participant S as Service
    participant DB as PostgreSQL
    UI->>SEC: POST /api/leave-requests/42/approve (LDSESSION cookie, X-XSRF-TOKEN)
    SEC->>SEC: session valid, absolute timeout, CSRF token
    SEC->>C: authenticated principal
    C->>C: @PreAuthorize permission, @Valid body
    C->>S: approve(user, 42, version, remarks)
    S->>DB: SELECT ... FOR UPDATE (request, then balance)
    S->>S: ReviewAuthority + LeaveTransitions
    S->>DB: update status, ledger row, approval row, audit row, notifications
    S-->>C: LeaveRequestDetail
    C-->>UI: 200 JSON (or RFC 9457 problem with a stable code)
```
