# Verification report

Results of the final verification on 29 November 2026, on the `main` branch. Every number below comes from an
actual run; nothing is estimated.

## Summary

| Check | Result |
|---|---|
| Backend tests (JUnit Jupiter, Mockito, Testcontainers PostgreSQL 18) | **645 passed**, 0 failed, 0 skipped (273 unit, 372 integration) |
| Backend coverage (JaCoCo) | **98.9 % lines, 94.2 % branches** overall; 85 % gate enforced on auth, security, leave, attendance, reports and dashboards |
| Mutation testing (PIT) | **99 % test strength**: 392 of the 396 mutants that unit tests reach are killed (workflow, balance, request, attendance, report and dashboard rules). Another 478 mutants sit in code exercised only by integration tests, which PIT does not run |
| Frontend tests (Vitest, Testing Library, MSW) | **255 passed** in 25 files; also green with the device clock in UTC, UTC+14 and UTC−11 |
| Frontend static checks | ESLint, TypeScript strict, production build, knip (unused code), WCAG contrast (130 colour pairs, both themes): all pass |
| End-to-end tests (Playwright, production jar, PostgreSQL) | **81 passed** in 6.7 min |
| Accessibility (axe-core, WCAG 2.2 A/AA) | **0 violations** on every page for every role, at 360/390/768/1024/1440/1920 px, light and dark (1,188 page checks) |
| Requirement traceability | **105 of 105** requirements have at least one tagged test; CI fails if any lose theirs |
| Docker image | Builds; runs in 512 MB; deployment checks pass; graceful shutdown on SIGTERM (CI) |
| Continuous integration | **All five GitHub Actions jobs green** (backend, frontend, end-to-end on Linux, Docker image, traceability), run 46260203751 |
| Live deployment | https://leavedesk-lfoo.onrender.com: deployment checks 6/6 passed; every demo role signs in |

## Modules

| Module | Status | Evidence |
|---|---|---|
| Authentication and sessions | Complete | `AuthIT`, `ChangePasswordIT`, `PasswordResetIT`, `SecureCookieIT`, `LoginRateLimiterTest`, e2e `auth`, `resilience`, `deployment` |
| Roles and permissions | Complete | `RoleMatrixIT`, authorisation tests in every module, e2e `access-control` (27 routes × 4 roles) |
| Employees, departments, schedules, settings | Complete | `Employee*IT`, `DepartmentIT`, `WorkScheduleIT`, `SettingsIT`, `ManagerRulesTest` |
| Leave types, policies, balances, ledger | Complete | `LeaveDurationTest`, `EntitlementPlannerTest`, `Ledger*`, `LeavePolicyIT`; ledger invariant asserted after every workflow test |
| Approval workflow | Complete | `LeaveTransitionsTest` (every action × status), `LeaveWorkflowIT`, `LeaveConcurrencyIT`, e2e `golden-path`, `leave-workflow` |
| Attendance and corrections | Complete | `AttendanceRulesTest`, attendance integration and concurrency tests, e2e `attendance` |
| Holidays and calendar | Complete | `HolidayIT` (re-quoting), `CalendarIT`, frontend calendar tests |
| Notifications and audit | Complete | `NotificationApiIT`, `AuditLogIT`, audit assertions in each module |
| Reports (JSON, CSV, PDF) | Complete | Hand-computed figures for all nine reports, `CsvWriterTest` (injection guard), PDF parsed back in tests, e2e `reports` |
| Dashboards | Complete | `Dashboard*IT` with query-count bounds, frontend dashboard tests |
| Frontend | Complete | 255 component and page tests; e2e and accessibility sweep over every page |
| Deployment | Complete | CI Docker job, e2e `deployment` against the image and the live site |

## Security checks

| Check | Result |
|---|---|
| Unauthorised API calls (every endpoint × role) | Rejected with 401/403 in integration tests; e2e repeats the checks through the browser |
| Record-level access (IDOR) | Employees cannot read other employees' private data; managers only their direct reports |
| Self-approval, stage skipping, double approval | Refused (403 `SELF_APPROVAL`, 409 `INVALID_TRANSITION`, 409 `STALE_VERSION`) |
| CSRF | State-changing requests without the token are refused (403 `CSRF_REJECTED`) |
| Session cookie (live) | `HttpOnly; Secure; SameSite=Lax` |
| Security headers (live) | CSP with `script-src 'self'` and `frame-ancestors 'none'`, `X-Frame-Options: DENY`, `nosniff`, strict referrer policy |
| CORS (live) | Requests from other origins receive no permission |
| Sign-in rate limiting | Blocks after 5 failures per email (and 20 per address) within 15 minutes |
| Failed sign-in audit | Records an email hash and reason, never the password or the plain email |
| CSV formula injection | Cells starting with `= + - @`, tab or CR are neutralised |
| Secrets in the bundle | No passwords, connection strings, private keys or `localhost` URLs (e2e `auth`) |
| Error responses | Unexpected errors return a generic message; internal details stay in the server log |

## Performance and resources

| Measurement | Result |
|---|---|
| Image | 167 MB compressed; a code change ships a ~0.5 MB layer |
| Startup (512 MB, 0.5 CPU) | 8.5 s locally; 37 s on Render including the database connection to Tokyo |
| Memory (512 MB limit) | 258 MB idle, 285 MB after 8,000 requests; 339 MB with the demo data loaded (docker compose) |
| Graceful shutdown | In-flight requests complete; container stops in under 1 s with exit code 143 |
| Live response times (Render Singapore → Supabase Tokyo) | Health 0.3–0.4 s; typical page data 0.7–1.2 s; employee dashboard 1.7 s |
| Frontend bundle | Main chunk 133 kB gzip; every page and the chart library load on demand |
| Database queries | List, dashboard and report endpoints have fixed query counts that do not grow with data (asserted in tests) |

## Known limitations

- The database is in Tokyo and the app in Singapore, so each query adds about 0.2 s. A Supabase project in
  Singapore would remove most of this.
- A free Supabase project pauses after seven days without activity; it must be resumed from the dashboard.
- Production runs PostgreSQL 17; the automated tests run on PostgreSQL 18. The schema uses only features present in
  both, and the production migrations ran cleanly on the empty Supabase database.
- Email delivery is supported but not configured, so it is unverified; administrators issue password-reset links
  instead.
- Overnight shifts are not supported (a check-out always closes the same day's record).
- Some audit summaries show internal action names (for example `manager approve`).
- On phones, wide tables scroll sideways inside their card without a visual hint that more columns exist.
- For a few endpoints an invalid request body from an unauthorised user is rejected with 400 before the permission
  check returns 403; no data is read or changed either way.
- The sign-in rate limiter is in memory: correct for the single instance deployed, reset on restart.

## How to reproduce

```bash
cd backend && ./mvnw verify                                   # backend tests + coverage gate
cd frontend && npm ci && npm run lint && npm run typecheck && npm test && npm run build && npm run knip && npm run check:contrast
scripts/build-app.sh && cd e2e && npm ci && npx playwright test   # needs PostgreSQL on localhost:55432
node scripts/traceability.mjs --strict
E2E_BASE_URL=https://leavedesk-lfoo.onrender.com DEMO_PASSWORD=… npx playwright test deployment   # live checks
```
