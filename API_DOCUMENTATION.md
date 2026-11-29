# LeaveDesk API

This document describes the REST API that the LeaveDesk web app uses. The exact request and response schemas are in
[`docs/openapi.json`](docs/openapi.json) (OpenAPI 3.1). It is generated from the running application and checked by
`OpenApiExportIT`, so it always matches the code. To regenerate it after changing an endpoint, run:

```
cd backend && ./mvnw test -Dtest=OpenApiExportIT -Dopenapi.write=true
```

Outside production, administrators can also fetch the live document from `GET /api/openapi` and browse it at
`/swagger-ui.html`. Both are disabled in production.

## Conventions

### Base path and format

- Every endpoint is under `/api` on the same origin as the web app. There is no cross-origin access.
- Request and response bodies are JSON (`application/json`). Errors are `application/problem+json`.
- Field names are camelCase. Enumerations are sent as their upper-case names, such as `PENDING_MANAGER`.

### Authentication

LeaveDesk uses server-side sessions, not tokens in browser storage.

1. `GET /api/auth/csrf` sets the `XSRF-TOKEN` cookie (readable by scripts).
2. `POST /api/auth/login` with `{"email", "password"}` and the `X-XSRF-TOKEN` header. On success the server sets
   the session cookie `LDSESSION` (HttpOnly, SameSite=Lax, Secure in production) and rotates `XSRF-TOKEN`, so the
   client must read the cookie again after signing in.
3. Every later request sends the cookies automatically. Sessions end after 30 minutes without activity and 12 hours
   after sign-in; an expired session yields `401 SESSION_EXPIRED` or `401 UNAUTHENTICATED`.
4. `POST /api/auth/logout` ends the session (`204`).

**CSRF.** Every `POST`, `PUT`, `PATCH` and `DELETE` request, including sign-in, must send the current value of the
`XSRF-TOKEN` cookie in the `X-XSRF-TOKEN` header. Otherwise the server answers `403 CSRF_REJECTED`.

**Permissions.** Roles (Employee, Manager, HR, Administrator) grant permissions. Each endpoint below names the
permission it needs; "signed in" means any authenticated user. Object-level rules apply on top: employees see their
own private records, managers see their direct reports only, and HR and administrators see everyone.

| Role | Permissions |
|---|---|
| Employee (everyone) | `SELF_SERVICE` |
| Manager | `TEAM_VIEW`, `LEAVE_APPROVE_MANAGER`, `REPORT_TEAM` |
| HR | `EMPLOYEE_VIEW_ALL`, `EMPLOYEE_MANAGE`, `LEAVE_VIEW_ALL`, `LEAVE_APPROVE_HR`, `ATTENDANCE_MANAGE`, `POLICY_MANAGE`, `BALANCE_ADJUST`, `HOLIDAY_MANAGE`, `REPORT_ORG`, `AUDIT_VIEW` |
| Administrator | `EMPLOYEE_VIEW_ALL`, `EMPLOYEE_MANAGE`, `REPORT_ORG`, `AUDIT_VIEW`, `AUDIT_VIEW_ALL`, `USER_MANAGE`, `ROLE_ASSIGN`, `DEPARTMENT_MANAGE`, `SETTINGS_MANAGE` |

### Errors

Every error is an [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) problem detail with a stable `code`:

```json
{
  "type": "about:blank",
  "title": "Bad Request",
  "status": 400,
  "detail": "The request contains invalid fields.",
  "instance": "/api/leave-requests",
  "code": "VALIDATION_FAILED",
  "errors": { "startDate": "Enter a start date." }
}
```

- Field validation errors carry `errors` (field name → message). Errors that are not tied to one field carry
  `messages` (a list).
- `detail` is a plain-English message that is safe to show to the user.
- Unknown routes, unsupported methods and unreadable bodies keep their HTTP status. They carry a matching code
  where one exists, otherwise `HTTP_<status>` (for example `HTTP_405`).

| Code | HTTP | Meaning |
|---|---|---|
| `VALIDATION_FAILED` | 400 | A field or parameter is missing or invalid |
| `MALFORMED_REQUEST` | 400 | The body could not be read (invalid JSON or wrong type) |
| `UNAUTHENTICATED` | 401 | Not signed in |
| `INVALID_CREDENTIALS` | 401 | Wrong email or password, or a disabled account (deliberately indistinguishable) |
| `SESSION_EXPIRED` | 401 | The session reached its idle or absolute limit |
| `FORBIDDEN` | 403 | The user lacks the permission or may not see this record |
| `CSRF_REJECTED` | 403 | The `X-XSRF-TOKEN` header is missing or does not match the cookie |
| `SELF_APPROVAL` | 403 | The user tried to review, adjust or edit their own request or record |
| `NOT_FOUND` | 404 | The resource does not exist |
| `DUPLICATE` | 409 | A unique value is already taken (email, employee ID, holiday date, pending correction, ...) |
| `STALE_VERSION` | 409 | The record changed since it was read; reload it and retry with the new `version` |
| `INVALID_TRANSITION` | 409 | The action is not allowed in the current status (for example, approving twice) |
| `LEAVE_OVERLAP` | 409 | The dates overlap a pending or approved leave request |
| `ALREADY_CHECKED_IN` | 409 | A check-in already exists for today |
| `NOT_CHECKED_IN` | 409 | Check-out without a check-in today |
| `ALREADY_CHECKED_OUT` | 409 | Today's check-out is already recorded |
| `HAS_DIRECT_REPORTS` | 409 | The employee still has active direct reports |
| `LAST_ADMIN` | 409 | The change would leave no active administrator |
| `DEPARTMENT_IN_USE` | 409 | The department still has active employees |
| `TOKEN_INVALID` | 410 | The password reset or setup link is invalid, used or expired |
| `BUSINESS_RULE` | 422 | A business rule was broken; `detail` explains which |
| `INSUFFICIENT_BALANCE` | 422 | Not enough leave balance |
| `NO_MANAGER` | 422 | The employee has no reporting manager, so leave cannot be submitted |
| `WRONG_PASSWORD` | 422 | The current password given for a password change is wrong |
| `RATE_LIMITED` | 429 | Too many failed sign-ins (5 per email or 20 per address in 15 minutes) |
| `INTERNAL` | 500 | An unexpected server error; nothing is revealed about its cause |

### Optimistic locking

Editable records return a `version`. Updates and workflow actions must send it back; if someone else changed the
record first, the server answers `409 STALE_VERSION`.

### Pagination and sorting

List endpoints that can grow take these query parameters and return a `PageResponse`:

| Parameter | Default | Notes |
|---|---|---|
| `page` | `0` | Zero-based page number |
| `size` | `20` | Page size, capped at 100 |
| `sort` | endpoint default | `field` or `field,asc` / `field,desc`; only the fields listed for the endpoint are accepted, anything else is `400 VALIDATION_FAILED` |

```json
{ "items": [ ... ], "page": 0, "size": 20, "totalItems": 57, "totalPages": 3 }
```

### Dates, times and time zone

- Dates are ISO `yyyy-MM-dd`, months `yyyy-MM`, wall-clock times `HH:mm`.
- Instants are ISO-8601 with an offset. Most (`submittedAt`, `createdAt`, …) are in UTC, for example
  `2026-11-25T04:30:00Z`. Attendance times (`checkIn`, `checkOut`, `serverTime`) and `/api/auth/me`'s `serverTime`
  carry the organisation's offset, for example `2026-11-25T10:00:00+05:30`, so the wall-clock time can be read
  directly. Both forms denote an exact moment; parse them as such rather than comparing strings.
- Business dates (attendance work date, "today", back-dating limits, date filters) are calendar days in the
  organisation's time zone (Asia/Kolkata by default, set in organisation settings). Check-in and check-out times
  always come from the server clock.
- Leave amounts are decimals with two places; half days count `0.50`.

## Endpoints

Each entry lists the method and path, the permission, the main request fields and the response. See
`docs/openapi.json` for every field and its constraints.

### Authentication and passwords

| Endpoint | Permission | Request | Response and notable errors |
|---|---|---|---|
| `GET /api/auth/csrf` | public | — | `204`; sets the `XSRF-TOKEN` cookie |
| `GET /api/auth/config` | public | — | `{organizationName, passwordResetByEmail}` for the sign-in page |
| `POST /api/auth/login` | public | `email`, `password` | `MeResponse`; `401 INVALID_CREDENTIALS`, `429 RATE_LIMITED` |
| `POST /api/auth/logout` | signed in | — | `204` |
| `GET /api/auth/me` | signed in | — | `MeResponse`: `userId`, `employeeId`, `email`, `displayName`, `designation`, `department`, `roles`, `permissions`, `mustChangePassword` |
| `POST /api/auth/change-password` | signed in | `currentPassword`, `newPassword` | `204`; ends the user's other sessions; `422 WRONG_PASSWORD`, `400` if the new password breaks the policy |
| `POST /api/auth/forgot-password` | public | `email` | `202` whether or not the account exists; emails a link only when mail is configured |
| `POST /api/auth/reset-password` | public | `token`, `newPassword` | `204`; ends every session of the user; `410 TOKEN_INVALID` |

Password policy: 12 to 72 bytes, at least three of lowercase, uppercase, digits and symbols, and not containing the
part of the email before the @.

### Employees, profile and lookups

| Endpoint | Permission | Request | Response and notable errors |
|---|---|---|---|
| `GET /api/employees` | signed in | `q`, `departmentId`, `managerId`, `status` (`ACTIVE` default, `INACTIVE`, `ALL`; inactive needs `EMPLOYEE_VIEW_ALL`), paging; sort `name`, `code`, `department`, `joiningDate`, `designation` | `PageResponse<DirectoryEntry>`: name, code, designation, department, work email |
| `GET /api/employees/{employeeId}` | signed in | — | `EmployeeView`; `details` (private fields, roles, policy, schedule) only for the person, their manager, HR and admins, otherwise `restricted: true` |
| `POST /api/employees` | `EMPLOYEE_MANAGE` (extra roles need `ROLE_ASSIGN`) | `email`, `employeeCode`, `firstName`, `lastName`, `designation`, `departmentId`, `managerId?`, `joiningDate`, `employmentType`, `leavePolicyId?`, `workScheduleId?`, `roles?` | `201 CreatedEmployee`: `employee`, `setupUrl`, `setupExpiresAt` (72-hour link to choose a password); `409 DUPLICATE` |
| `PUT /api/employees/{employeeId}` | `EMPLOYEE_MANAGE` | the create fields (policy and schedule required) plus `version` | `EmployeeView`; manager changes move pending manager-stage leave to the new manager; `409 STALE_VERSION`, `422` for manager cycles |
| `GET /api/me/profile` | signed in | — | `ProfileView` of the signed-in user |
| `PUT /api/me/profile` | signed in | `phone`, `dateOfBirth`, `address`, `emergencyContactName`, `emergencyContactPhone`, `version` | `ProfileView`; only these fields can be self-edited |
| `GET /api/lookups` | signed in | — | Options for forms: departments, managers, leave policies, work schedules |
| `GET /api/search` | signed in | `q` | `{employees (max 8), departments (max 5)}`, limited to what the user may see |

### Users and roles

| Endpoint | Permission | Request | Response and notable errors |
|---|---|---|---|
| `GET /api/users` | `USER_MANAGE` | `q`, `role`, `active`, paging; sort `name`, `email`, `code`, `department`, `lastLoginAt` | `PageResponse<UserSummary>` |
| `GET /api/roles` | `USER_MANAGE` or `ROLE_ASSIGN` | — | Roles with their permissions (read-only matrix) |
| `PUT /api/users/{userId}/roles` | `ROLE_ASSIGN` | `roles` (Employee is always kept) | `UserSummary`; ends the user's sessions; `409 LAST_ADMIN`, `409 HAS_DIRECT_REPORTS` when removing Manager |
| `PATCH /api/users/{userId}/status` | `USER_MANAGE` | `active` | `UserSummary`; deactivation sets the exit date, ends sessions, cancels pending leave and reverses future approved leave; `409 LAST_ADMIN`, `409 HAS_DIRECT_REPORTS`, `422` for one's own account |
| `POST /api/users/{userId}/reset-link` | `USER_MANAGE` | — | `{resetUrl, expiresAt}`, a one-time link to pass on in person |

### Organisation

| Endpoint | Permission | Request | Response and notable errors |
|---|---|---|---|
| `GET /api/departments` | signed in | — | Departments with head and active headcount |
| `POST /api/departments` | `DEPARTMENT_MANAGE` | `code`, `name`, `description?`, `headEmployeeId?` | `201 DepartmentView`; `409 DUPLICATE` |
| `PUT /api/departments/{departmentId}` | `DEPARTMENT_MANAGE` | as create, plus `version` | `DepartmentView` |
| `PATCH /api/departments/{departmentId}/status` | `DEPARTMENT_MANAGE` | `active` | `DepartmentView`; `409 DEPARTMENT_IN_USE` |
| `GET /api/work-schedules` | signed in | — | Schedules: start and end time, grace minutes, half- and full-day minutes, working days, default flag |
| `POST /api/work-schedules` | `SETTINGS_MANAGE` | `name`, `startTime`, `endTime`, `graceMinutes`, `halfDayMinutes`, `fullDayMinutes`, `workingDays`, `isDefault?` | `201 ScheduleView` |
| `PUT /api/work-schedules/{scheduleId}` | `SETTINGS_MANAGE` | as create, plus `version` | `ScheduleView` |
| `GET /api/settings` | `SETTINGS_MANAGE` | — | Name, address, time zone, holiday reminder days, correction window, comp-off validity, holiday re-calculation switch, `version` |
| `PUT /api/settings` | `SETTINGS_MANAGE` | all settings fields plus `version` | `SettingsView`; `400` for an unknown time zone |

### Holidays and calendar

| Endpoint | Permission | Request | Response and notable errors |
|---|---|---|---|
| `GET /api/holidays` | signed in | `year?` (default: current year) | Holidays: `date`, `name`, `type` (`PUBLIC`, `ORGANIZATIONAL`), `description`, `version` |
| `POST /api/holidays` | `HOLIDAY_MANAGE` | `date`, `name`, `type`, `description?` | `201`; re-prices pending and future approved leave on that date; `409 DUPLICATE` |
| `PUT /api/holidays/{id}` | `HOLIDAY_MANAGE` | as create, plus `version` | Updated holiday; moving it re-prices both dates; `422 INSUFFICIENT_BALANCE` if a re-price would overdraw a balance |
| `DELETE /api/holidays/{id}?version=` | `HOLIDAY_MANAGE` | — | `204`; re-prices affected leave |
| `GET /api/calendar` | signed in | `month` (`yyyy-MM`), `scope` (`me` default, `team` needs `TEAM_VIEW`, `org` needs `LEAVE_VIEW_ALL`), `departmentId?` (only with `org`) | `{month, days[]}`: each day's kind, holiday, own attendance and the pending or approved leave in scope |

### Leave types, policies and balances

| Endpoint | Permission | Request | Response and notable errors |
|---|---|---|---|
| `GET /api/leave-types` | signed in | `includeInactive` (honoured for `POLICY_MANAGE`) | Leave types and their rules |
| `POST /api/leave-types` | `POLICY_MANAGE` | `code`, `name`, `description?`, `paid`, `requiresBalance`, `allowHalfDay`, `maxBackdateDays`, `maxConsecutiveDays?`, `compOff`, `color`, `active`, `sortOrder` | `201 LeaveTypeResponse`; `409 DUPLICATE` |
| `PUT /api/leave-types/{id}` | `POLICY_MANAGE` | as create, plus `version` | `LeaveTypeResponse` |
| `GET /api/leave-policies` | `POLICY_MANAGE` | — | Policies with their effective-dated rules |
| `POST /api/leave-policies` | `POLICY_MANAGE` | `name`, `description?`, `isDefault`, `active`, `rules[]` (`leaveTypeId`, `annualQuota`, `accrual` `ANNUAL`/`MONTHLY`/`NONE`, `carryForwardCap`, `effectiveFrom`) | `201 PolicyResponse` |
| `PUT /api/leave-policies/{id}` | `POLICY_MANAGE` | `name`, `description`, `isDefault`, `active`, `version` (rules change only through the next endpoint) | `PolicyResponse` |
| `PUT /api/leave-policies/{id}/rules` | `POLICY_MANAGE` | `rules[]` | `PolicyResponse`; adds new rule versions; past ledger entries never change |
| `GET /api/leave-balances/me` | signed in | `year?` | Balances of every active type: `allocated`, `carried`, `adjusted`, `used`, `pending`, `available` (null when unlimited) |
| `GET /api/leave-balances` | signed in; the person, their manager or `LEAVE_VIEW_ALL` | `employeeId`, `year?` (2000 to next year) | As above; `403` for anyone else |
| `GET /api/leave-balances/{balanceId}/ledger` | as above | — | Ledger entries: `type`, `amount`, `requestId`, `actor`, `note`, `createdAt`. The balance columns always equal these totals |
| `POST /api/leave-balances/adjustments` | `BALANCE_ADJUST` | `employeeId`, `leaveTypeId`, `year`, `amount` (−365 to 365, non-zero), `note` (3 to 300 characters) | `201 BalanceResponse`; notifies the employee; `403 SELF_APPROVAL` for one's own balance, `422 INSUFFICIENT_BALANCE` |

### Leave requests and approvals

Statuses: `PENDING_MANAGER` → `PENDING_HR` → `APPROVED`, or `REJECTED_BY_MANAGER`, `REJECTED_BY_HR`, `CANCELLED`.
Submitting reserves the days, final approval deducts them, rejection or cancellation releases or reverses them.

| Endpoint | Permission | Request | Response and notable errors |
|---|---|---|---|
| `POST /api/leave-requests/quote` | signed in | `leaveTypeId`, `startDate`, `endDate`, `session?` (`FULL_DAY` default, `FIRST_HALF`, `SECOND_HALF`) | `QuoteResponse`: `days`, `workingDates`, `excludedDates` (weekends and holidays), `available`, `projected`, `valid`, `problems[]` (rule problems are returned here, not as errors) |
| `POST /api/leave-requests` | signed in | quote fields plus `reason` (3 to 1000 characters) | `201 Detail`; `409 LEAVE_OVERLAP`, `422 INSUFFICIENT_BALANCE`, `422 NO_MANAGER`, `422 BUSINESS_RULE` (back-dating, maximum length, crossing 31 December, no working days, half day not allowed) |
| `GET /api/leave-requests` | signed in | `scope` (`mine` default, `team` needs `TEAM_VIEW`, `all` needs `LEAVE_VIEW_ALL`), `status`, `from`, `to`, `employeeId`, `leaveTypeId`, paging; sort `submittedAt` (default, newest first), `startDate`, `status` | `PageResponse<Item>` |
| `GET /api/leave-requests/{id}` | the applicant, their manager or `LEAVE_VIEW_ALL` | — | `Detail`: request, `timeline[]` (action, acting role, actor, from and to status, remarks, time), `balance`, `allowedActions` for the viewer, `version` |
| `POST /api/leave-requests/{id}/approve` | the applicant's current manager (manager stage) or an HR user other than the applicant and the manager-stage approver (HR stage); an administrator acts as HR only when no such HR user exists | `remarks?`, `version` | `Detail`; `403 SELF_APPROVAL`, `403 FORBIDDEN`, `409 INVALID_TRANSITION` (stages cannot be skipped), `409 STALE_VERSION` |
| `POST /api/leave-requests/{id}/reject` | as approve | `remarks` (required), `version` | `Detail` |
| `POST /api/leave-requests/{id}/cancel` | the applicant | `remarks?`, `version` | `Detail`; pending requests any time, approved leave only before it starts (`422` otherwise) |
| `POST /api/leave-requests/{id}/curtail` | `LEAVE_APPROVE_HR` | `newEndDate`, `remarks`, `version` | `Detail`; shortens approved full-day leave that has started and returns the unused days; `403 SELF_APPROVAL` |
| `GET /api/approvals/queue` | signed in (empty without approval rights) | — | `{items[], count}`, oldest first, at most 100: each item has the request, its `stage` (`MANAGER`, `HR`) and `overlaps[]` (teammates' pending or approved leave in the same dates) |

### Comp-off

| Endpoint | Permission | Request | Response and notable errors |
|---|---|---|---|
| `POST /api/comp-off` | signed in | `workDate` (a weekend or holiday with a completed attendance record, within the correction window), `reason` | `201 CompOffResponse`: 1 day for a full day's work, 0.5 for half; `409 DUPLICATE`, `422 BUSINESS_RULE` |
| `GET /api/comp-off/mine` | signed in | paging; sort `workDate` (default, newest first), `createdAt` | `PageResponse<CompOffResponse>` |
| `GET /api/comp-off/queue` | `ATTENDANCE_MANAGE` | paging; sort `workDate`, `createdAt` (default, oldest first) | Pending requests of other people |
| `POST /api/comp-off/{id}/approve` | `ATTENDANCE_MANAGE` | `remarks?`, `version` | Credits the comp-off leave type, valid for the organisation's validity period; `403 SELF_APPROVAL`, `409 INVALID_TRANSITION` |
| `POST /api/comp-off/{id}/reject` | `ATTENDANCE_MANAGE` | `remarks` (3 to 1000 characters), `version` | `CompOffResponse` |
| `POST /api/comp-off/{id}/cancel` | the applicant | `version` | Withdraws a pending request |

### Attendance

Day statuses: `PRESENT` (at least the schedule's full-day minutes, 8 hours by default), `HALF_DAY` (at least half-day
minutes), `SHORT_DAY`, `WORKED_HOLIDAY`, `IN_PROGRESS` (today, not checked out), `MISSING_CHECKOUT` (earlier day,
not checked out), plus the derived `ABSENT`, `ON_LEAVE`, `HALF_DAY_LEAVE`, `HOLIDAY`, `WEEKEND`, `NOT_CHECKED_IN`
(today, no check-in yet), `UPCOMING` (future dates) and `NOT_JOINED`, for which no record is stored. Late means checking
in after the start time plus the grace period; early departure means checking out before the scheduled end. Half-day
leave halves the thresholds.

| Endpoint | Permission | Request | Response and notable errors |
|---|---|---|---|
| `POST /api/attendance/check-in` | `SELF_SERVICE` | — | Today's record (server time); `409 ALREADY_CHECKED_IN`, `422` on full-day leave |
| `POST /api/attendance/check-out` | `SELF_SERVICE` | — | The completed record; `409 NOT_CHECKED_IN`, `409 ALREADY_CHECKED_OUT` |
| `GET /api/attendance/me/today` | `SELF_SERVICE` | — | Today's status, times and the schedule |
| `GET /api/attendance/me` | `SELF_SERVICE` | `month?` (`yyyy-MM`, default current) | Every day of the month with its derived status, plus a summary |
| `GET /api/attendance/employees/{employeeId}` | the person, their manager or `ATTENDANCE_MANAGE` | `month?` | As above; `403` otherwise |
| `GET /api/attendance/team` | `TEAM_VIEW` or `ATTENDANCE_MANAGE` | `date?`, `departmentId?` (needs `ATTENDANCE_MANAGE`) | Each team member's status for the day and a summary; managers see direct reports only |
| `GET /api/attendance` | `ATTENDANCE_MANAGE` | `from`, `to`, `employeeId`, `departmentId`, `status` (stored statuses, `MISSING_CHECKOUT`, `IN_PROGRESS`), `late`, paging; sort `workDate` (default, newest first), `employee` | `PageResponse<AttendanceRow>` |
| `POST /api/attendance` | `ATTENDANCE_MANAGE` | `employeeId`, `workDate`, `checkIn`, `checkOut` (`HH:mm`), `reason` (5 to 1000 characters) | `201 AttendanceRow`; `409 DUPLICATE` if the day exists, `403 SELF_APPROVAL`, `422` for future times or dates before joining |
| `PUT /api/attendance/{id}` | `ATTENDANCE_MANAGE` | `checkIn`, `checkOut`, `reason`, `version` | `AttendanceRow`; notifies the employee; `409 STALE_VERSION` |
| `POST /api/attendance-corrections` | `SELF_SERVICE` | `workDate` (past, within the correction window, 30 days by default), `checkIn`, `checkOut`, `reason` | `201 CorrectionView`; `409 DUPLICATE` if one is already pending for the date |
| `GET /api/attendance-corrections/mine` | `SELF_SERVICE` | paging; sort `workDate` (default, newest first), `createdAt` | `PageResponse<CorrectionView>` |
| `GET /api/attendance-corrections/queue` | `ATTENDANCE_MANAGE` | `status` (`PENDING` default), paging; sort `workDate`, `createdAt` (default, oldest first) | Other people's corrections |
| `POST /api/attendance-corrections/{id}/approve` | `ATTENDANCE_MANAGE` | `remarks?`, `version` | Writes the record with the requested times; `403 SELF_APPROVAL`, `409 INVALID_TRANSITION` |
| `POST /api/attendance-corrections/{id}/reject` | `ATTENDANCE_MANAGE` | `remarks` (required), `version` | `CorrectionView` |
| `POST /api/attendance-corrections/{id}/cancel` | the requester | — | Withdraws a pending correction |

### Notifications and audit

| Endpoint | Permission | Request | Response and notable errors |
|---|---|---|---|
| `GET /api/notifications` | signed in | `unreadOnly`, `page`, `size` (newest first, no sorting) | `PageResponse<Item>`: `type`, `title`, `body`, `link`, `read`, `createdAt` |
| `GET /api/notifications/unread-count` | signed in | — | `{count}` |
| `POST /api/notifications/{notificationId}/read` | the recipient | — | `204` |
| `POST /api/notifications/read-all` | signed in | — | `204` |
| `GET /api/audit-logs` | `AUDIT_VIEW` (leave, balance, attendance, policy and employee categories) or `AUDIT_VIEW_ALL` (everything) | `category`, `actorId`, `entityType`, `entityId`, `from`, `to`, `q`, `page`, `size` (newest first) | `PageResponse<Entry>`: actor, action, category, entity, summary, `before`, `after`, address, time; `403` for a category outside the user's scope |

### Health

`GET /actuator/health`, `/actuator/health/liveness` and `/actuator/health/readiness` are public and return only
`{"status": "UP"}` or `DOWN`. They are not part of the `/api` document.
