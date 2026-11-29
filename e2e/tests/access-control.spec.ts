import { expect, test, type Page } from '@playwright/test';

import { resetDemo, signIn, type Account } from '../support/app';
import { apiGet, apiPost, employeeIdByName } from '../support/helpers';

/** The role → permission matrix seeded by V2__reference_data.sql. Every account also has the Employee role. */
const ROLE_PERMISSIONS = {
  EMPLOYEE: ['SELF_SERVICE'],
  MANAGER: ['TEAM_VIEW', 'LEAVE_APPROVE_MANAGER', 'REPORT_TEAM'],
  HR: ['EMPLOYEE_VIEW_ALL', 'EMPLOYEE_MANAGE', 'LEAVE_VIEW_ALL', 'LEAVE_APPROVE_HR', 'ATTENDANCE_MANAGE', 'POLICY_MANAGE',
    'BALANCE_ADJUST', 'HOLIDAY_MANAGE', 'REPORT_ORG', 'AUDIT_VIEW'],
  ADMIN: ['EMPLOYEE_VIEW_ALL', 'EMPLOYEE_MANAGE', 'REPORT_ORG', 'AUDIT_VIEW', 'AUDIT_VIEW_ALL', 'USER_MANAGE', 'ROLE_ASSIGN',
    'DEPARTMENT_MANAGE', 'SETTINGS_MANAGE'],
} as const;

/** The demo accounts' roles (DemoRoster): Neha Kapoor (hr@) is HR and a manager. */
const ROLES: Record<Exclude<Account, 'hr2'>, (keyof typeof ROLE_PERMISSIONS)[]> = {
  employee: ['EMPLOYEE'],
  manager: ['EMPLOYEE', 'MANAGER'],
  hr: ['EMPLOYEE', 'MANAGER', 'HR'],
  admin: ['EMPLOYEE', 'ADMIN'],
};

const permissionsOf = (account: keyof typeof ROLES) => new Set<string>(ROLES[account].flatMap((role) => ROLE_PERMISSIONS[role]));

/** Every application route with the permissions of which a user needs any one (none: every signed-in user). */
const ROUTES: [string, string[]][] = [
  ['/', []],
  ['/leave', []],
  ['/leave/apply', []],
  ['/leave/balances', []],
  ['/leave/comp-off', []],
  ['/leave/comp-off/review', ['ATTENDANCE_MANAGE']],
  ['/leave/policies', ['POLICY_MANAGE']],
  ['/approvals', ['LEAVE_APPROVE_MANAGER', 'LEAVE_APPROVE_HR', 'ROLE_ASSIGN']],
  ['/calendar', []],
  ['/calendar/team', ['TEAM_VIEW']],
  ['/calendar/organisation', ['LEAVE_VIEW_ALL']],
  ['/holidays', []],
  ['/attendance', ['SELF_SERVICE']],
  ['/attendance/corrections', ['SELF_SERVICE']],
  ['/attendance/team', ['TEAM_VIEW', 'ATTENDANCE_MANAGE']],
  ['/attendance/records', ['ATTENDANCE_MANAGE']],
  ['/employees', []],
  ['/employees/new', ['EMPLOYEE_MANAGE']],
  ['/departments', []],
  ['/reports', []],
  ['/admin/users', ['USER_MANAGE']],
  ['/admin/roles', ['USER_MANAGE', 'ROLE_ASSIGN']],
  ['/admin/settings', ['SETTINGS_MANAGE']],
  ['/admin/schedules', ['SETTINGS_MANAGE']],
  ['/admin/audit', ['AUDIT_VIEW', 'AUDIT_VIEW_ALL']],
  ['/notifications', []],
  ['/account', []],
];

/** Sidebar entries and the permissions they need, from the features' nav.ts files. */
const NAV: [string, string[]][] = [
  ['Home', []],
  ['Apply for leave', []],
  ['My leave', []],
  ['Calendar', []],
  ['My attendance', ['SELF_SERVICE']],
  ['Holidays', []],
  ['Notifications', []],
  ['Approvals', ['LEAVE_APPROVE_MANAGER', 'LEAVE_APPROVE_HR', 'ROLE_ASSIGN']],
  ['Team calendar', ['TEAM_VIEW']],
  ['Team attendance', ['TEAM_VIEW', 'ATTENDANCE_MANAGE']],
  ['Directory', []],
  ['Departments', []],
  ['Leave policies', ['POLICY_MANAGE']],
  ['Attendance register', ['ATTENDANCE_MANAGE']],
  ['Corrections review', ['ATTENDANCE_MANAGE']],
  ['Comp-off review', ['ATTENDANCE_MANAGE']],
  ['Reports & analytics', []],
  ['Users & access', ['USER_MANAGE']],
  ['Roles & permissions', ['USER_MANAGE', 'ROLE_ASSIGN']],
  ['Organisation settings', ['SETTINGS_MANAGE']],
  ['Work schedules', ['SETTINGS_MANAGE']],
  ['Audit log', ['AUDIT_VIEW', 'AUDIT_VIEW_ALL']],
];

const allowed = (granted: Set<string>, required: string[]) => required.length === 0 || required.some((p) => granted.has(p));

const UNAUTHORIZED = 'You do not have access to this page';
const BROKEN = ['Page not found', 'Something went wrong', 'A new version is available', 'LeaveDesk could not start'];

/** Records console errors and failed API calls; 401 and 403 answers are expected on forbidden data. */
function watch(page: Page) {
  const problems: string[] = [];
  page.on('console', (message) => {
    if (message.type() !== 'error') return;
    if (/Failed to load resource: the server responded with a status of 40[13]/.test(message.text())) return;
    problems.push(`console: ${message.text()}`);
  });
  page.on('pageerror', (error) => problems.push(`page error: ${error.message}`));
  page.on('response', (response) => {
    const url = new URL(response.url());
    if (url.pathname.startsWith('/api/') && response.status() >= 400 && ![401, 403].includes(response.status())) {
      problems.push(`${response.request().method()} ${url.pathname}${url.search} → ${response.status()}`);
    }
  });
  return problems;
}

test.beforeAll(async ({ request }) => {
  test.setTimeout(180_000);
  await resetDemo(request);
});

for (const account of ['employee', 'manager', 'hr', 'admin'] as const) {
  test(`[REQ-RBAC-01] [REQ-UI-02] [REQ-UI-09] [REQ-E2E-02] ${account}: every route renders its page or the Unauthorized page`, async ({ page }) => {
    test.setTimeout(240_000);
    const problems = watch(page);
    await signIn(page, account);
    const granted = permissionsOf(account);
    const me = await apiGet<{ permissions: string[] }>(page, '/api/auth/me');
    expect(new Set(me.permissions)).toEqual(granted);

    const sidebar = page.getByRole('navigation', { name: 'Main' }).first();
    const expectedNav = NAV.filter(([, required]) => allowed(granted, required)).map(([label]) => label);
    await expect(sidebar.getByRole('link').first()).toBeVisible();
    expect((await sidebar.getByRole('link').allInnerTexts()).map((text) => text.trim()).sort()).toEqual([...expectedNav].sort());

    for (const [path, required] of ROUTES) {
      await test.step(path, async () => {
        await page.goto(path);
        const heading = page.getByRole('main').getByRole('heading', { level: 1 }).first();
        await expect(heading, `${path} shows a page heading`).toBeVisible();
        await page.waitForLoadState('networkidle');
        const title = (await heading.innerText()).trim();
        if (allowed(granted, required)) {
          expect(title, `${account} may open ${path}`).not.toBe(UNAUTHORIZED);
          expect(BROKEN, `${path} is not an error page`).not.toContain(title);
          await expect(page.getByRole('button', { name: 'Try again' }), `${path} loaded its data`).toHaveCount(0);
        } else {
          expect(title, `${account} may not open ${path}`).toBe(UNAUTHORIZED);
        }
      });
    }
    expect(problems).toEqual([]);
  });
}

test('[REQ-UI-09] an unknown route shows the Not found page', async ({ page }) => {
  await signIn(page, 'employee');
  for (const path of ['/no-such-page', '/leave/no-such-tab', '/leave/requests/999999']) {
    await page.goto(path);
    await expect(page.getByRole('heading', { name: 'Page not found' })).toBeVisible();
    await expect(page.getByRole('link', { name: 'Go to home' })).toBeVisible();
  }
});

test('[REQ-RBAC-02] [REQ-RBAC-05] an employee cannot read colleagues\' private records or call HR and admin APIs', async ({ page }) => {
  await signIn(page, 'employee');
  const me = await apiGet<{ employeeId: number }>(page, '/api/auth/me');
  const colleague = await employeeIdByName(page, 'Ishaan Gupta');

  const own = await apiGet<{ restricted: boolean; details: unknown }>(page, `/api/employees/${me.employeeId}`);
  expect(own.restricted).toBeFalsy();
  expect(own.details).toBeTruthy();
  const other = await apiGet<{ restricted: boolean; details: unknown }>(page, `/api/employees/${colleague}`);
  expect(other.restricted).toBe(true);
  expect(other.details ?? null).toBeNull();
  expect(JSON.stringify(other)).not.toMatch(/phone|dateOfBirth|address|emergency/i);

  for (const path of [
    `/api/attendance/employees/${colleague}`,
    `/api/leave-balances?employeeId=${colleague}`,
    '/api/leave-requests?scope=team',
    '/api/leave-requests?scope=all',
    '/api/attendance',
    '/api/attendance/team',
    '/api/attendance-corrections/queue',
    '/api/users',
    '/api/settings',
    '/api/leave-policies',
    '/api/audit-logs',
  ]) {
    expect((await page.request.get(path)).status(), path).toBe(403);
  }
  const holiday = await apiPost(page, '/api/holidays', { date: '2026-12-31', name: 'New Year Eve', type: 'ORGANIZATIONAL' });
  expect(holiday.status()).toBe(403);
  const adjust = await apiPost(page, '/api/leave-balances/adjustments', {
    employeeId: me.employeeId, leaveTypeId: 1, year: 2026, amount: 5, note: 'Self-granted leave',
  });
  expect(adjust.status()).toBe(403);

  await page.goto(`/employees/${colleague}`);
  await expect(page.getByRole('heading', { name: 'Ishaan Gupta' })).toBeVisible();
  await expect(page.getByRole('main')).not.toContainText(/Date of birth|Emergency contact/);
});

test('[REQ-RBAC-03] a manager reaches direct reports only', async ({ page }) => {
  await signIn(page, 'manager');
  const report = await employeeIdByName(page, 'Aarav Patel');
  const outsider = await employeeIdByName(page, 'Neeraj Agarwal');

  expect((await page.request.get(`/api/attendance/employees/${report}`)).status()).toBe(200);
  expect((await page.request.get(`/api/leave-balances?employeeId=${report}`)).status()).toBe(200);
  const mine = await apiGet<{ restricted: boolean }>(page, `/api/employees/${report}`);
  expect(mine.restricted).toBeFalsy();

  expect((await page.request.get(`/api/attendance/employees/${outsider}`)).status()).toBe(403);
  expect((await page.request.get(`/api/leave-balances?employeeId=${outsider}`)).status()).toBe(403);
  const other = await apiGet<{ restricted: boolean }>(page, `/api/employees/${outsider}`);
  expect(other.restricted).toBe(true);
  const team = await apiGet<{ items: { employee: { id: number } }[] }>(page, '/api/leave-requests?scope=team&size=100');
  expect(team.items.map((item) => item.employee.id)).not.toContain(outsider);
  const teamDay = await apiGet<{ members: { employee: { id: number } }[] }>(page, '/api/attendance/team');
  expect(teamDay.members.map((member) => member.employee.id)).toContain(report);
  expect(teamDay.members.map((member) => member.employee.id)).not.toContain(outsider);
});
