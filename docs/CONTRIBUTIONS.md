# Team responsibilities

All three members collaborated on integration, documentation, code review and deployment. Each member is the
primary owner of, and should be able to explain in the viva, the areas below.

## Member 1 — Java backend, authentication and employee management

| Area | Where to look |
|---|---|
| Spring Boot foundation, configuration, error model | `backend/src/main/java/com/leavedesk/common/**`, `application.yml` |
| Database design and migrations | `backend/src/main/resources/db/migration/V1__baseline_schema.sql`, `V2__reference_data.sql` |
| Authentication, sessions, CSRF, rate limiting | `auth/**`, `common/security/**` |
| Roles and permissions, access policy | `user/**`, `common/security/AccessPolicy.java`, `Permission.java` |
| Employee profiles, directory, departments, schedules, settings | `employee/**`, `department/**`, `schedule/**`, `settings/**`, `search/**` |
| Audit trail and notifications | `audit/**`, `notification/**` |
| Tests | `common/security/AuthIT`, `auth/*IT`, `user/*IT`, `employee/*IT`, `schema/SchemaIT` |

## Member 2 — Java business logic and workflows

| Area | Where to look |
|---|---|
| Leave types and policies | `leave/type/**`, `leave/policy/**` |
| Balance engine and ledger, accrual, carry-forward | `leave/balance/**` (`LedgerPoster`, `EntitlementService`, `domain/EntitlementPlanner`) |
| Multi-level approval workflow and state machine | `leave/workflow/LeaveWorkflow.java`, `leave/request/domain/LeaveTransitions.java`, `ReviewAuthority.java` |
| Leave duration and submission rules | `leave/request/domain/LeaveDuration.java`, `SubmissionRules.java` |
| Holidays and calendar | `holiday/**`, `calendar/**` |
| Attendance and corrections | `attendance/**` (`AttendanceRules`, `AttendanceHistoryService`) |
| Comp-off | `leave/compoff/**` |
| Transactions, locking and concurrency | `LeaveWorkflow`, `AttendanceRecorder`, `LeaveConcurrencyIT`, attendance concurrency tests |
| Tests | `leave/**/*Test`, `leave/**/*IT`, `attendance/**`, mutation testing (`-Pmutation`) |

## Member 3 — Frontend, reporting and end-to-end testing

| Area | Where to look |
|---|---|
| Design system and tokens | `frontend/src/styles/tokens.css`, `frontend/src/components/ui/**`, `frontend/scripts/check-contrast.mjs` |
| Application shell, routing, auth | `frontend/src/app/**`, `frontend/src/auth/**`, `frontend/src/lib/**` |
| Role dashboards | `frontend/src/features/dashboard/**`, `backend/.../dashboard/**` |
| Pages | `frontend/src/features/{leave,approvals,calendar,holidays,leave-admin,attendance,people,admin,notifications,account}` |
| Reports and exports | `frontend/src/features/reports/**`, `backend/.../report/**` (CSV writer, PDF renderer) |
| Frontend tests | `frontend/src/**/*.test.tsx` (Vitest + Testing Library + MSW) |
| End-to-end and visual tests | `e2e/tests/**` (Playwright, axe-core) |
