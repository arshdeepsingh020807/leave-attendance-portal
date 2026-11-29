# Test plan

Every requirement has an ID. Every test that proves a requirement carries that ID:

- **Java:** `@Tag("REQ-LV-03")` on the test method (several tags are allowed).
- **Vitest / Playwright:** the ID in the test title, for example `it('[REQ-UI-05] disables submit while saving', …)`.

`scripts/traceability.mjs` scans both test trees and fails if any ID below has no test. CI runs it on every push.

## Requirements

| ID | Requirement |
|---|---|
| REQ-AUTH-01 | Sign in and sign out with email and password |
| REQ-AUTH-02 | Passwords stored as BCrypt (cost 12) hashes; password policy enforced |
| REQ-AUTH-03 | Sessions end after 30 minutes idle and 12 hours absolute |
| REQ-AUTH-04 | Change password (current password required; other sessions revoked) |
| REQ-AUTH-05 | Password reset with hashed, single-use, expiring tokens (email or admin-issued link) |
| REQ-AUTH-06 | Sign-in rate limiting per email and per client address |
| REQ-AUTH-07 | Session cookie is HttpOnly, Secure (production) and SameSite=Lax |
| REQ-AUTH-08 | CSRF protection on every state-changing request |
| REQ-AUTH-09 | No cross-origin access (strict CORS) |
| REQ-AUTH-10 | Deactivated accounts cannot sign in and lose their live sessions |
| REQ-AUTH-11 | Failed sign-ins are audited without storing the password or email |
| REQ-AUTH-12 | Security headers (CSP, frame, referrer, content-type) on every response |
| REQ-RBAC-01 | Role → permission matrix seeded and enforced on the backend |
| REQ-RBAC-02 | Employees cannot read or change other employees' private records |
| REQ-RBAC-03 | Managers can access only their direct reports |
| REQ-RBAC-04 | Nobody can approve or review their own request |
| REQ-RBAC-05 | Administrative and HR APIs reject other roles, even when called directly |
| REQ-RBAC-06 | Role assignment by admins only; the last active admin cannot be removed |
| REQ-RBAC-07 | Global search returns only records the user may see |
| REQ-EMP-01 | Create and edit employees; unique employee ID and email |
| REQ-EMP-02 | Employee directory with search, filters, sorting and pagination |
| REQ-EMP-03 | Employees edit only the permitted fields of their own profile |
| REQ-EMP-04 | Manager assignment without cycles or self-management |
| REQ-EMP-05 | Deactivation keeps history and cancels or reverses outstanding leave |
| REQ-EMP-06 | Department management |
| REQ-EMP-07 | Configurable work schedules (hours, grace, working days) |
| REQ-EMP-08 | Organisation settings (name, time zone, rule switches) |
| REQ-LV-01 | Configurable leave types (paid, balance, half-day, back-dating, limits) |
| REQ-LV-02 | Leave policies with per-type quota, accrual and carry-forward rules |
| REQ-LV-03 | Leave duration excludes weekends and holidays; half days count 0.5 |
| REQ-LV-04 | Quote shows duration, available balance and projected balance before submitting |
| REQ-LV-05 | Submission rules: overlap, back-dating, maximum length, calendar year, zero days, manager required |
| REQ-LV-06 | Insufficient balance is rejected |
| REQ-LV-07 | Balance ledger: reserve on submit, deduct on approval, release or reverse on rejection or cancellation |
| REQ-LV-08 | Yearly allocation pro-rated by joining month; monthly accrual idempotent |
| REQ-LV-09 | Carry-forward capped per leave type at year end |
| REQ-LV-10 | HR balance adjustments with a mandatory reason |
| REQ-LV-11 | Unpaid leave needs no balance but is tracked |
| REQ-LV-12 | Comp-off credit for approved holiday work, with expiry |
| REQ-LV-13 | Cancellation rules for pending and approved leave |
| REQ-LV-14 | HR can shorten (curtail) approved leave that has started |
| REQ-LV-15 | Holiday changes re-calculate affected requests |
| REQ-LV-16 | Concurrent submissions and approvals never corrupt balances |
| REQ-WF-01 | Explicit state machine for leave statuses |
| REQ-WF-02 | Manager stage: only the employee's current manager |
| REQ-WF-03 | HR stage: any other HR user; admin fallback when none is eligible |
| REQ-WF-04 | Every action records actor, role, time, previous and new status, remarks |
| REQ-WF-05 | No stage can be skipped |
| REQ-WF-06 | Duplicate and concurrent approvals are rejected safely |
| REQ-WF-07 | Notifications on every workflow step |
| REQ-WF-08 | Approval queue flags overlapping team leave |
| REQ-ATT-01 | Check-in and check-out use server time |
| REQ-ATT-02 | Duplicate check-in, check-out without check-in and duplicate check-out are rejected |
| REQ-ATT-03 | Working hours, late arrival, early departure and half-day status |
| REQ-ATT-04 | Monthly history derives absent, weekend, holiday and leave days without fabricating records |
| REQ-ATT-05 | Missing check-out is detected |
| REQ-ATT-06 | Work dates follow the organisation's time zone |
| REQ-ATT-07 | Attendance corrections approved by HR |
| REQ-ATT-08 | Team attendance for managers |
| REQ-ATT-09 | HR can view and edit attendance records |
| REQ-ATT-10 | Concurrent attendance actions are safe |
| REQ-ATT-11 | Holiday and weekend work is recorded and can earn comp-off |
| REQ-CAL-01 | Holiday management by HR |
| REQ-CAL-02 | Monthly calendar: holidays, weekends, approved and pending leave, attendance; team view for managers |
| REQ-CAL-03 | Upcoming holiday notifications |
| REQ-NOT-01 | Persistent notifications with read/unread state and unread count |
| REQ-NOT-02 | Notifications are never duplicated |
| REQ-AUD-01 | Audit trail for sensitive operations with before and after values |
| REQ-AUD-02 | Audit log viewing scoped by role |
| REQ-RPT-01 | Monthly attendance report |
| REQ-RPT-02 | Individual employee attendance report |
| REQ-RPT-03 | Department-wise report |
| REQ-RPT-04 | Leave utilisation report |
| REQ-RPT-05 | Leave balance report |
| REQ-RPT-06 | Absenteeism report |
| REQ-RPT-07 | Late arrival report |
| REQ-RPT-08 | Working-hours summary |
| REQ-RPT-09 | Approval history report |
| REQ-RPT-10 | CSV export escapes special characters and neutralises formulas |
| REQ-RPT-11 | PDF export with organisation header, filters, summary, table and page numbers |
| REQ-RPT-12 | Reports are scoped to what the requester may see |
| REQ-RPT-13 | Exports match the selected filters and the database |
| REQ-DASH-01 | Employee dashboard |
| REQ-DASH-02 | Manager dashboard |
| REQ-DASH-03 | HR dashboard |
| REQ-DASH-04 | Administrator dashboard |
| REQ-UI-01 | Design system with light and dark themes |
| REQ-UI-02 | Application shell with role-based navigation |
| REQ-UI-03 | Global search |
| REQ-UI-04 | Notification centre |
| REQ-UI-05 | Forms: validation, required markers, duplicate-submit protection, confirmation for destructive actions |
| REQ-UI-06 | Data tables: search, filter, sort, pagination, loading, empty and error states |
| REQ-UI-07 | Responsive layouts from 360 px to 1920 px |
| REQ-UI-08 | Accessibility (WCAG 2.2 AA target) |
| REQ-UI-09 | Unauthorized, not-found and error pages |
| REQ-UI-10 | Expired sessions return the user to sign-in |
| REQ-DEP-01 | Production Docker image builds and runs |
| REQ-DEP-02 | Render DATABASE_URL is converted to JDBC settings |
| REQ-DEP-03 | Health checks for liveness and readiness |
| REQ-DEP-04 | Deep links work after a page refresh |
| REQ-DEP-05 | No secrets or localhost URLs in the frontend bundle |
| REQ-DEP-06 | Migrations run on an empty database |
| REQ-DEP-07 | Graceful shutdown |
| REQ-E2E-01 | Golden path: check-in, leave request, manager and HR approval, balance, calendar, report |
| REQ-E2E-02 | Negative paths: rejection, cancellation, bad credentials, forbidden routes, insufficient balance, duplicates, expiry, network failure |

## Layers

| Layer | Tool | Runs against |
|---|---|---|
| Unit | JUnit Jupiter 6, Mockito, AssertJ | Plain objects, fixed clocks |
| Integration | Spring Boot test + MockMvc | PostgreSQL 18 in Testcontainers, full Flyway schema |
| Frontend | Vitest, React Testing Library, MSW (tests only) | jsdom |
| End-to-end | Playwright | Production jar + PostgreSQL, `e2e` profile |
| Visual and accessibility | Playwright + axe-core | Every page each role may open, 6 widths, light and dark with `VISUAL_FULL=1`; by default each page once at 390 and 1440 px. `SHOTS_DIR=<dir>` saves full-page screenshots |
| Mutation | PIT | Workflow, balance and attendance rules |

Results of the latest full run are recorded in `docs/VERIFICATION_REPORT.md`.
