# Viva guide

A short tour of LeaveDesk for the evaluation: what to demonstrate, how each part works, and where the Java
concepts appear in the code.

## 1. Five-minute demo

Run the app with demo data (DEPLOYMENT.md → "Local run"); every demo account uses `DEMO_PASSWORD`.

1. **Employee** `employee@meridian.example`: dashboard (today, balances, trend) → *My attendance* → check in → *Apply
   for leave*: the summary counts only working days and excludes holidays → submit.
2. **Manager** `manager@meridian.example`: *Approvals* shows the request with an overlap alert → approve.
3. **HR** `hr@meridian.example`: *Approvals* → final approval. Show *Leave policies* and *Holidays*.
4. **Employee** again: the notification, the balance reduced by exactly the requested days, the leave on the
   calendar, and *Reports → Leave utilisation* downloaded as CSV and PDF.
5. **Administrator** `admin@meridian.example`: *Users* (roles, deactivation), *Roles* matrix, *Audit log* with
   before/after values.

## 2. Architecture in one paragraph

One Spring Boot 4.1 application (Java 21) serves both the REST API under `/api` and the compiled React app, so the
browser talks to a single origin and the session cookie never needs to cross sites. The backend is a modular
monolith: each feature (`auth`, `employee`, `leave`, `attendance`, `report`, …) has controllers, services,
repositories and domain classes, and features talk to each other only through public services and Spring events.
PostgreSQL 18 holds all state, including sessions, and Flyway creates the schema from an empty database.

## 3. How the important parts work

**Sign-in and security.** Passwords are BCrypt hashes (cost 12). A successful sign-in stores the security context in
a server-side session (Spring Session JDBC) and sends an HttpOnly, Secure, SameSite=Lax cookie. Every
state-changing request must echo the `XSRF-TOKEN` cookie in an `X-XSRF-TOKEN` header (CSRF protection). Sessions
end after 30 minutes idle or 12 hours in total, and are revoked when an account is deactivated, its roles change
or its password changes. Five failed sign-ins per email in 15 minutes trigger a lockout window.

**Authorisation.** Roles grant permissions from a seeded matrix. Controllers check permissions with
`@PreAuthorize("hasAuthority('LEAVE_APPROVE_HR')")`; `AccessPolicy` checks *whose* data is touched (yourself, your
direct reports, or everyone). Hiding a button in the UI is never the protection.

**Leave balance ledger.** A balance row holds allocated, carried, adjusted, used and pending days, but every change
goes through `LedgerPoster`, which writes one ledger row and updates one column. Submitting *reserves* days
(pending), final approval *deducts* them (used), rejection or cancellation *releases* or *reverses* them. Tests
check after every workflow that the balance columns equal the ledger sums. A database CHECK constraint makes a
negative capped balance impossible even if the code had a bug.

**Approval workflow.** `LeaveTransitions` is an explicit state table; `LeaveWorkflow` is the only class that changes
a status. It locks the request row, then the balance row (always in that order, to avoid deadlocks), re-checks the
state, applies the transition, posts the ledger change, records the approval history and audit entry, and sends
notifications. A stale `version` from the client gives 409, so two managers clicking "Approve" at once cannot
deduct twice.

**Attendance.** Check-in uses the server clock and the organisation's time zone; `INSERT … ON CONFLICT DO NOTHING`
makes a double check-in impossible. `AttendanceRules` decides late arrival, early departure and the day's status.
Absent, weekend, holiday and leave days are *derived* when a month is read; nothing is fabricated.

**Reports.** One `ReportService` builds a typed result; the same result is rendered as JSON (preview), CSV and PDF,
so the three always agree. CSV cells starting with `=`, `+`, `-`, `@`, tab or carriage return are prefixed with a
quote to stop spreadsheet formula injection.

## 4. Java concepts and where to find them

| Concept | Example in the code |
|---|---|
| Encapsulation | `LeaveRequest` changes its status only through `moveTo(...)`, called by `LeaveWorkflow` after `LeaveTransitions` allows it; `UserAccount.getRoles()` returns a copy |
| Abstraction and interfaces | `AccountMailer` (implemented by `SmtpAccountMailer`), Spring Data repository interfaces |
| Polymorphism | `AccountMailer` swapped for a mock in tests; `ApiException` subclasses `RuntimeException` and is handled uniformly by `GlobalExceptionHandler` |
| Enums with behaviour | `LedgerEntryType` knows which balance column it moves and its sign; `ErrorCode` carries its HTTP status and message |
| Records | Every request and response DTO (`LoginRequest`, `MeResponse`, `PageResponse<T>`) |
| Generics | `PageResponse<T>.of(Page<E>, Function<E, T>)`, `ApiException` details maps, `EnumMap<LeaveAction, EnumMap<LeaveStatus, LeaveStatus>>` |
| Collections | `EnumSet` for roles and permissions, `EnumMap` for the transition table, `Map` of holidays by date |
| Streams | Report aggregation, attendance summaries, notification fan-out |
| Exception handling | `ApiException` + `ErrorCode`, database constraint names mapped to friendly errors, RFC 9457 problem responses |
| Dependency injection | Constructor injection everywhere (`LeaveWorkflow`, `AttendanceService`, …) |
| Transactions | `@Transactional` services; pessimistic row locks in the workflow; `@Version` optimistic locking |
| Immutability | `BigDecimal` leave amounts, `java.time` values, records |
| SOLID | Single-purpose classes (`LeaveDuration`, `SubmissionRules`, `ReviewAuthority`); modules depend on interfaces and events, not on each other's internals |

## 5. Testing story

- **Unit tests** (JUnit Jupiter + Mockito) for every rule: durations, transitions, accrual, attendance thresholds,
  CSV escaping, rate limiting.
- **Integration tests** run the whole application against a real PostgreSQL 18 in Testcontainers: authorisation for
  every role, IDOR attempts, constraints, concurrency (parallel submissions, double approvals, parallel check-ins).
- **Mutation testing** (PIT) deliberately breaks the code; more than 90 % of mutants are caught.
- **Frontend tests** (Vitest + Testing Library + MSW) cover forms, validation, permissions, loading and error states.
- **End-to-end tests** (Playwright) run the production jar in a real browser: the full workflow from check-in to
  report, plus rejection, cancellation, forbidden pages, expired sessions and network failures.
- **Accessibility**: axe-core on every page in light and dark themes, plus an automated WCAG contrast check.
- **Traceability**: every requirement in TEST_PLAN.md has at least one tagged test; CI checks it.

## 6. Likely questions

- *Why sessions instead of JWT?* An HttpOnly cookie cannot be stolen by injected JavaScript, sessions can be
  revoked instantly, and same-origin deployment removes the cross-site cookie problem.
- *How do you stop double deductions?* Row locks in a fixed order, a version check, one ledger row per change, a
  CHECK constraint, and concurrency tests that prove it.
- *What happens to a manager's pending approvals when the manager changes?* The manager stage always belongs to
  the employee's *current* manager, and the new manager is notified.
- *Why is a request across 31 December refused?* Balances are per calendar year; splitting keeps each year's ledger
  correct (DECISIONS.md).
- *How is time handled?* All timestamps are stored in UTC (`timestamptz`); work dates use the organisation's time
  zone; the browser takes "today" from the server, not the device clock.
