# LeaveDesk

An enterprise leave and attendance management portal. Employees check in and out, apply for leave and follow
its approval; managers review their team's requests and attendance; HR gives final approval and runs the
organisation's leave policies, holidays and reports; administrators manage accounts, roles and settings.

Built with **Java 21 and Spring Boot 4.1**, **React 19 and TypeScript**, and **PostgreSQL**, deployed as a single
Docker service on Render with a Supabase database.

## Features

- **Multi-level approval:** employee → reporting manager → HR, with an explicit state machine, a visible approval
  timeline, overlap alerts for the team and protection against self-approval and double approval.
- **Leave balances you can audit:** every allocation, accrual, carry-forward, reservation, deduction, reversal and
  adjustment is a ledger entry. Half days, weekends, holidays, back-dating limits, overlaps and insufficient
  balances are all handled.
- **Attendance:** server-time check-in and check-out, late arrival, early departure, half and short days,
  missing check-outs, monthly history, team view, HR edits and HR-approved corrections.
- **Holiday and team calendars** with weekends, holidays, approved and pending leave.
- **Reports:** nine reports (monthly attendance, individual attendance, department summary, leave utilisation,
  leave balances, absenteeism, late arrivals, working hours, approval history) as a preview, CSV or PDF.
- **Dashboards** for employees, managers, HR and administrators.
- **Security:** server-side sessions with HttpOnly cookies, CSRF protection, BCrypt passwords, sign-in rate
  limiting, 12-hour absolute session limit, role and record-level authorisation, audit trail.
- **Notifications** in the app for every workflow step and upcoming holidays.
- Responsive from 360 px phones to 1920 px screens, light and dark themes, WCAG 2.2 AA colour contrast.

## Quick start

Requirements: Docker. Then:

```bash
# A passphrase of your own: 12+ characters with three of lower case, upper case, digit, symbol.
printf 'APP_SEED_DEMO=true\nDEMO_PASSWORD=Your-Own-Passphrase-42\n' > .env
docker compose up --build
```

Open <http://localhost:8080> and sign in with one of the demo accounts below. The first start creates the schema
and the demo organisation; later starts keep the data.

### Demo accounts

All demo accounts use the `DEMO_PASSWORD` you set. Demo data is never created unless `APP_SEED_DEMO=true`.

| Account | Role | Good for showing |
|---|---|---|
| `employee@meridian.example` | Employee | Check-in, applying for leave, balances, calendar, own reports |
| `manager@meridian.example` | Manager | Team approvals with overlap alerts, team attendance and calendar |
| `hr@meridian.example` | HR | Final approvals, policies, holidays, balance adjustments, organisation reports |
| `admin@meridian.example` | Administrator | Users and roles, departments, settings, audit log |

### Development mode

```bash
docker run -d --name leavedesk-db -e POSTGRES_DB=leavedesk -e POSTGRES_USER=leavedesk \
  -e POSTGRES_PASSWORD=leavedesk -p 5432:5432 postgres:18-alpine
cd backend && APP_SEED_DEMO=true DEMO_PASSWORD='Your-Own-Passphrase-42' ./mvnw spring-boot:run
cd frontend && npm ci && npm run dev    # http://localhost:5173, proxies /api to :8080
```

## Tests

| Layer | Command | What it covers |
|---|---|---|
| Backend unit + integration | `cd backend && ./mvnw verify` | Business rules, every API, authorisation, concurrency, migrations on PostgreSQL 18 (Testcontainers), 85 % coverage gate |
| Mutation testing | `cd backend && ./mvnw -Pmutation test-compile org.pitest:pitest-maven:mutationCoverage` | Whether the tests catch deliberately broken rules |
| Frontend | `cd frontend && npm run lint && npm run typecheck && npm test && npm run build && npm run knip && npm run check:contrast` | Components, pages, forms, permissions, contrast |
| End-to-end | `scripts/build-app.sh && cd e2e && npx playwright test` | Real browser against the production jar (needs PostgreSQL on port 55432) |
| Traceability | `node scripts/traceability.mjs` | Every requirement in TEST_PLAN.md has a test |

GitHub Actions runs all of these on every push.

## Project structure

```
backend/     Spring Boot application (com.leavedesk.<feature>), Flyway migrations, tests
frontend/    React + TypeScript single-page app (src/features/<feature>, src/components/ui)
e2e/         Playwright end-to-end, visual and accessibility tests
docs/        OpenAPI spec, screenshots, viva guide, team responsibilities, verification report
scripts/     Build and traceability scripts
Dockerfile   Multi-stage build: frontend → backend jar → slim Java 21 runtime
render.yaml  Render Blueprint: web service + managed PostgreSQL
```

## Documentation

| Document | Contents |
|---|---|
| [ARCHITECTURE.md](ARCHITECTURE.md) | Architecture, conventions, ER, state, class, use-case and deployment diagrams |
| [DECISIONS.md](DECISIONS.md) | Every business rule and technical decision, with the reason |
| [API_DOCUMENTATION.md](API_DOCUMENTATION.md) | Every endpoint, permission and error code ([OpenAPI](docs/openapi.json)) |
| [TEST_PLAN.md](TEST_PLAN.md) | Requirements, test layers and traceability |
| [DEPLOYMENT.md](DEPLOYMENT.md) | Render deployment, environment variables, local runs, troubleshooting |
| [IMPLEMENTATION_PLAN.md](IMPLEMENTATION_PLAN.md) | Phases and acceptance criteria |
| [docs/VIVA_GUIDE.md](docs/VIVA_GUIDE.md) | Demo script, how it works, Java concepts used |
| [docs/CONTRIBUTIONS.md](docs/CONTRIBUTIONS.md) | Team responsibilities |
| [docs/VERIFICATION_REPORT.md](docs/VERIFICATION_REPORT.md) | Final verification results |
