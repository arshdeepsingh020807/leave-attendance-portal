# Implementation plan

LeaveDesk was built in nine phases. Each phase ended only when its tests passed; later phases never weakened
earlier tests.

| Phase | Scope | Exit criteria |
|---|---|---|
| 1. Architecture and planning | Requirements, business rules (DECISIONS.md), schema, API contract, role matrix, design direction | Every requirement has an ID in TEST_PLAN.md |
| 2. Foundation | Spring Boot 4.1 project, Flyway baseline schema and reference data, error model, sessions, CSRF, rate limiting, clock and time zone, Testcontainers harness; React app with the design system | Migrations run on an empty PostgreSQL 18; foundation tests and coverage gate pass |
| 3. Identity and people | Passwords and reset links, users and roles, employees, departments, schedules, settings, audit and notification APIs, search | Authorisation matrix, IDOR, session-revocation and duplicate tests pass |
| 4. Core business logic | Leave types and policies, ledger-backed balances, accrual and carry-forward, approval workflow, holidays, calendar, comp-off; attendance, history, corrections | Unit tests for every rule, concurrency tests, ledger invariant after every workflow test, mutation testing ≥ 90 % |
| 5. Frontend | Application shell, sign-in and account, leave, approvals, calendar, attendance, directory, administration pages | Component and page tests; screenshots reviewed at 360, 768 and 1440 px in both themes |
| 6. Integration and reporting | Nine reports with JSON preview, CSV and PDF; four dashboards; demo organisation; OpenAPI export | Hand-computed report figures match; PDF parsed back in tests; CSV injection guard tested |
| 7. Quality assurance | Playwright end-to-end suite against the production jar, visual and accessibility sweep, security checks | Golden path and negative paths pass in CI; axe-core reports no violations |
| 8. Deployment | Docker image, Render Blueprint, compose, CI with backend, frontend, end-to-end, traceability and Docker jobs | Image runs in 512 MB; CI green on every push; live deployment verified |
| 9. Final review | Code review, simplification, documentation, verification report | docs/VERIFICATION_REPORT.md records the actual results |

## Module ownership

The project is divided between three members (see docs/CONTRIBUTIONS.md). Modules communicate only through
public services and synchronous Spring events (`EmployeeEvents`, `HolidayChanged`), so each member's code can be
developed and tested independently.

## Acceptance criteria by module

| Module | Accepted when |
|---|---|
| Authentication | Sign-in, sign-out, change and reset password work; sessions expire after 30 minutes idle and 12 hours in total; deactivation and role changes end sessions; repeated failures are rate-limited; cookies are HttpOnly, Secure and SameSite=Lax |
| Roles and access | Every endpoint enforces its permission on the server; employees see only their own private data; managers only their direct reports; nobody approves their own request |
| Employees and departments | Unique employee IDs and emails; searchable, paginated directory; manager assignment without cycles; deactivation keeps history and cancels or reverses outstanding leave |
| Leave | Durations exclude weekends and holidays; half days count 0.5; overlaps, back-dating, insufficient balance and calendar-year rules are enforced; every balance change is a ledger entry and the balance always equals the ledger |
| Workflow | Employee → manager → HR with no skipped stage; every action records actor, role, time, statuses and remarks; concurrent or repeated actions are refused safely |
| Attendance | Server-time check-in and check-out; late, early, half-day and missing check-out are detected; absent, weekend, holiday and leave days are derived, never fabricated; corrections need HR approval |
| Calendar and holidays | Month view with holidays, weekends, approved and pending leave; holiday changes re-calculate affected leave |
| Reports | Nine reports filtered by period, employee, department, leave type and status; CSV and PDF match the preview exactly |
| Dashboards | Figures for each role come from real records and match the reports |
| Frontend | Every page works with the real API at 360–1920 px in light and dark themes, with no accessibility violations |
| Deployment | One Docker image serves the app and API; health checks, migrations and graceful shutdown work on Render |
