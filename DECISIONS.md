# Decisions

Each entry records what was decided, why, and what it costs. Business rules are defaults chosen where the brief
was silent; most are configurable in organisation settings, leave types or policies.

## Platform

| Decision | Reason | Trade-off |
|---|---|---|
| Java 21, Spring Boot **4.1.2** | Newest Boot release at least two weeks old on 2026-11-28 (4.2.0 and 4.1.3 were 9 days old) | Misses 4.2 features, none of which are needed |
| JUnit Jupiter **6.0.3** (managed by Boot 4.1) | The brief names JUnit 5; JUnit 6 is its successor with the same Jupiter API, and Boot 4.1 manages it | None for test code; PIT's JUnit 5 plugin was verified to work with it |
| springdoc 3.2.0, OpenPDF 3.0.5, Maven 3.10.0 | Same two-week rule; newer patch releases were days old | — |
| TypeScript **5.9.3**, not 7.0 | typescript-eslint (`<6.1`) and openapi-typescript (`^5`) do not support TypeScript 7 yet | Slower type checks than the native compiler |
| React Router 8 (`react-router`, `react-router/dom`) | `react-router-dom` no longer exists in v8 | — |
| Modular monolith | One deployable keeps hosting cheap and transactions simple; modules are separated by package and events | Modules share one database and one release cycle |
| Single same-origin deployment (Spring serves the SPA) | `*.onrender.com` is a public suffix, so a split static site + API would need third-party cookies, which Safari blocks; same origin also removes CORS | Frontend and backend deploy together |
| Server-side sessions in PostgreSQL (Spring Session JDBC), not JWT in browser storage | HttpOnly cookies cannot be read by scripts (XSS cannot steal them); sessions can be revoked instantly; survive redeploys | One table read per request |
| CSRF: cookie-to-header token (`XSRF-TOKEN` → `X-XSRF-TOKEN`), rotated at sign-in | Standard protection for cookie sessions in SPAs | The app re-fetches the token after sign-in |
| PostgreSQL: Supabase (PostgreSQL 17) in production, PostgreSQL 18 in tests and compose | Supabase's free tier keeps hosting cost to the web service alone; every schema feature used exists in both versions | Production is one major version behind the tests; the database sits in Tokyo, adding about 0.2 s per query from the Singapore app |

## Security

- **Passwords:** BCrypt cost 12 behind `DelegatingPasswordEncoder` (algorithm can be upgraded later). Policy: 12–128
  characters, three of four character classes, must not contain the email name.
- **Sessions:** 30 minutes idle (Spring Session) and 12 hours absolute (`AbsoluteSessionTimeoutFilter`). Deactivation,
  role changes, password changes and resets revoke the user's sessions.
- **Sign-in rate limit:** 5 failures per email and 20 per client address in 15 minutes, in memory. Correct for the
  single instance the app runs as; it resets on restart. Behind Render, the client address comes only from the edge
  header named in `CLIENT_IP_HEADER` (`True-Client-IP`), never from the client-controlled left side of
  `X-Forwarded-For`. The per-email limit always applies, so address spoofing cannot bypass it.
- **Failed sign-ins** are audited with a SHA-256 hash of the email, the address and a reason; never the password
  or the plain email.
- **Error responses** never reveal whether an account exists: unknown email, wrong password and disabled account all
  return the same `INVALID_CREDENTIALS`.
- **Swagger UI** is disabled in production; the API is documented in API_DOCUMENTATION.md and the committed OpenAPI
  file. In development it requires an administrator.
- **Content Security Policy:** scripts and fonts from the app's own origin only; inline styles are allowed because the
  chart library sets them.
- **Password reset without email:** if SMTP is not configured, an administrator issues a one-time link from User
  Management. New accounts receive a 72-hour setup link instead of a password chosen by someone else.

## Organisation and people

- Every user account has exactly one employee record (administrators included), so every actor has a department,
  a schedule and a leave policy.
- Roles are fixed (Employee, Manager, HR, Administrator) and grant permissions from a seeded matrix. Administrators
  assign roles; editing the permission matrix itself is not offered because it enables privilege escalation.
- The directory (name, designation, department, work email) is visible to every employee; private details (phone,
  address, date of birth, emergency contact, balances, attendance) only to the person, their direct manager, HR and
  administrators.
- Managers see **direct reports only**; a manager's manager does not inherit access.
- A manager with active direct reports cannot be deactivated until the reports are reassigned.
- Deactivation keeps every historical record. Pending leave is cancelled and future approved leave is reversed
  automatically, all audited.

## Leave

- **Leave year** = calendar year. A request may not cross 31 December; the employee splits it.
- **Duration** counts working days of the employee's schedule, minus holidays. Half days (morning or afternoon) are
  allowed for single-day requests of types that permit them and count as 0.5. A request with no working days is
  rejected.
- **Balance timing:** reserved (pending) on submission; converted to used on final HR approval; released on rejection
  or cancellation while pending; reversed when approved leave is cancelled before it starts or curtailed by HR after
  it starts. Every change is a ledger entry, and the balance columns always equal the ledger totals.
- **Allocation:** annual quotas are granted on 1 January, pro-rated by joining month (rounded down to half days) for
  people who join during the year. Monthly accrual credits one twelfth on the first of each month and is idempotent.
  Carry-forward at year end is capped per leave type; the remainder lapses.
- **Defaults** (Standard policy): Casual 12/year monthly, no carry; Sick 10/year, no carry, may be applied up to 7
  days after the fact; Earned 15/year monthly, carry up to 30; Compensatory credited per approved holiday work,
  expiring after 90 days; Unpaid without a balance.
- **Overlaps** are rejected in the service and, as a backstop, by a PostgreSQL exclusion constraint. Morning and
  afternoon half days on the same date do not overlap.
- **Policy changes** take effect through new effective-dated rules and apply to allocations and accruals made after
  the change; past entries are never rewritten.
- **Holiday changes** re-calculate pending and future approved requests and post the difference to the ledger.

## Approval workflow

- Employee → current reporting manager → HR. No stage can be skipped. A request without a manager cannot be
  submitted (HR assigns one first).
- The manager stage belongs to the employee's manager **at the time of the action**, so reassignment moves pending
  requests to the new manager, who is notified.
- The HR stage can be completed by any HR user other than the applicant and the manager-stage approver. If no such
  HR user exists, an administrator may act; the approval is recorded as `ADMIN_AS_HR`.
- Nobody can act on their own request. Rejections require remarks.
- Concurrent actions are serialised with row locks and optimistic versions; the second action receives 409.

## Attendance

- Times come from the server clock; the work date is the date in the organisation's time zone (Asia/Kolkata by
  default). Changing the zone affects only later records.
- Late = check-in after start + grace (15 minutes by default). Early departure = check-out before the scheduled end.
  At least 8 hours is a full day, at least 4 hours a half day, less is a short day. On a half-day leave the thresholds
  halve.
- Check-in is blocked on full-day approved leave. Work on a weekend or holiday is recorded as worked-holiday time and
  can be claimed as comp-off.
- Absent, weekend, holiday and leave days are derived when attendance is read; no rows are fabricated.
- A day left open becomes "missing check-out" and is fixed by a correction request (up to 30 days back), approved by
  HR. Overnight shifts are out of scope.

## Implementation details decided during the build

- **Holiday changes that would overdraw a balance** (for example removing a holiday under approved leave when the
  balance is exhausted) are refused with `INSUFFICIENT_BALANCE`; HR adjusts the balance first. A request left with
  no working days by a new holiday is cancelled by the system and the employee is notified.
- **Curtailing** applies only to approved full-day leave of more than one day that has already started.
- **Scheduled jobs** (accrual, comp-off expiry, holiday reminders) run every six hours instead of once a month or
  day. Every entry they create is idempotent, so repeats are harmless and the first run after midnight on the 1st
  lands promptly in any time zone. Accrual also catches up at start-up.
- **Carry-forward** is posted when the new year's balance is first needed, from the previous year's available
  balance with pending days treated as spent.
- **Password length** is capped at 72 bytes because BCrypt ignores (and Spring Security 7 rejects) anything longer.
- **Wall-clock times** (schedule start and end) are stored without zone conversion; `hibernate.jdbc.time_zone` is
  deliberately not set because it shifted `LocalTime` values by the JVM offset.
- **Known limitation:** for a few endpoints a request with an invalid body is rejected with 400 before the
  permission check runs, so an unauthorised caller sees 400 instead of 403. No data is read or changed either way.
