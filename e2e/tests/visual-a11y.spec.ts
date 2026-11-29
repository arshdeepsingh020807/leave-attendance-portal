import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';

import AxeBuilder from '@axe-core/playwright';
import { expect, test, type Browser, type BrowserContext, type Locator, type Page } from '@playwright/test';

import { resetDemo, setClock, signIn, type Account } from '../support/app';

/**
 * Visual, responsive and accessibility sweep (REQ-UI-07, REQ-UI-08). Every page each role may open is checked for
 * axe WCAG 2.2 A/AA violations, horizontal overflow, console errors, failed requests and unnamed controls.
 *
 * By default every page is checked once, at 390 px and 1440 px with alternating themes. VISUAL_FULL=1 checks every
 * role × page at all six widths in both themes. SHOTS_DIR=<dir> saves a full-page screenshot of every check.
 */

// Wednesday 2 December 2026, 10:30 in Asia/Kolkata.
const NOW = '2026-12-02T05:00:00Z';
const FULL = process.env.VISUAL_FULL === '1';
const SHOTS_DIR = process.env.SHOTS_DIR;

const WIDTHS = { 360: 780, 390: 844, 768: 1024, 1024: 768, 1440: 900, 1920: 1080 } as const;
type Width = keyof typeof WIDTHS;
type Theme = 'light' | 'dark';
const THEME_KEY = 'leavedesk.theme';
const AXE_TAGS = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'];

const ROLES = ['employee', 'manager', 'hr', 'admin'] as const satisfies readonly Account[];
type Role = (typeof ROLES)[number];

interface Me {
  employeeId: number;
  permissions: string[];
}

interface Ids {
  leaveRequest?: number;
  employee: number;
  department?: number;
  report?: string;
}

interface PageSpec {
  name: string;
  path: (ids: Ids) => string | undefined;
  /** Any one of these permissions opens the page; none listed means every signed-in user. */
  any?: readonly string[];
  all?: readonly string[];
  /** The role that checks this page in the default subset. */
  subset: Role;
}

const PAGES: readonly PageSpec[] = [
  { name: 'dashboard-my-day', path: () => '/?view=me', subset: 'employee' },
  { name: 'dashboard-team', path: () => '/?view=team', any: ['TEAM_VIEW'], subset: 'manager' },
  { name: 'dashboard-organisation', path: () => '/?view=organisation', all: ['REPORT_ORG', 'LEAVE_APPROVE_HR'], subset: 'hr' },
  { name: 'dashboard-admin', path: () => '/?view=admin', any: ['USER_MANAGE'], subset: 'admin' },
  { name: 'leave', path: () => '/leave', subset: 'employee' },
  { name: 'leave-apply', path: () => '/leave/apply', subset: 'employee' },
  { name: 'leave-balances', path: () => '/leave/balances', subset: 'employee' },
  { name: 'leave-request', path: (ids) => ids.leaveRequest ? `/leave/requests/${ids.leaveRequest}` : undefined, subset: 'employee' },
  { name: 'comp-off', path: () => '/leave/comp-off', subset: 'employee' },
  { name: 'comp-off-review', path: () => '/leave/comp-off/review', any: ['ATTENDANCE_MANAGE'], subset: 'hr' },
  { name: 'leave-policies', path: () => '/leave/policies', any: ['POLICY_MANAGE'], subset: 'hr' },
  { name: 'approvals', path: () => '/approvals', any: ['LEAVE_APPROVE_MANAGER', 'LEAVE_APPROVE_HR'], subset: 'manager' },
  { name: 'calendar', path: () => '/calendar', subset: 'employee' },
  { name: 'calendar-team', path: () => '/calendar/team', any: ['TEAM_VIEW', 'LEAVE_VIEW_ALL'], subset: 'manager' },
  { name: 'calendar-organisation', path: () => '/calendar/organisation', any: ['LEAVE_VIEW_ALL'], subset: 'hr' },
  { name: 'holidays', path: () => '/holidays', subset: 'employee' },
  { name: 'attendance', path: () => '/attendance', any: ['SELF_SERVICE'], subset: 'employee' },
  { name: 'attendance-corrections', path: () => '/attendance/corrections', any: ['SELF_SERVICE'], subset: 'employee' },
  { name: 'attendance-team', path: () => '/attendance/team', any: ['TEAM_VIEW', 'ATTENDANCE_MANAGE'], subset: 'manager' },
  { name: 'attendance-records', path: () => '/attendance/records', any: ['ATTENDANCE_MANAGE'], subset: 'hr' },
  { name: 'employees', path: () => '/employees', subset: 'hr' },
  { name: 'employee-profile', path: (ids) => `/employees/${ids.employee}`, subset: 'employee' },
  { name: 'employee-new', path: () => '/employees/new', any: ['EMPLOYEE_MANAGE'], subset: 'hr' },
  { name: 'departments', path: () => '/departments', subset: 'admin' },
  { name: 'department', path: (ids) => ids.department ? `/departments/${ids.department}` : undefined, subset: 'admin' },
  { name: 'reports', path: () => '/reports', subset: 'hr' },
  { name: 'report-preview', path: (ids) => ids.report && `/reports?type=${ids.report}`, subset: 'hr' },
  { name: 'admin-users', path: () => '/admin/users', any: ['USER_MANAGE'], subset: 'admin' },
  { name: 'admin-roles', path: () => '/admin/roles', any: ['USER_MANAGE', 'ROLE_ASSIGN'], subset: 'admin' },
  { name: 'admin-settings', path: () => '/admin/settings', any: ['SETTINGS_MANAGE'], subset: 'admin' },
  { name: 'admin-schedules', path: () => '/admin/schedules', any: ['SETTINGS_MANAGE'], subset: 'admin' },
  { name: 'admin-audit', path: () => '/admin/audit', any: ['AUDIT_VIEW', 'AUDIT_VIEW_ALL'], subset: 'admin' },
  { name: 'notifications', path: () => '/notifications', subset: 'manager' },
  { name: 'account', path: () => '/account', subset: 'employee' },
  { name: 'not-found', path: () => '/this-page-does-not-exist', subset: 'employee' },
  { name: 'forbidden', path: () => '/admin/users', subset: 'employee' },
];

function mayOpen(spec: PageSpec, me: Me): boolean {
  if (spec.name === 'forbidden') return !me.permissions.includes('USER_MANAGE');
  const any = !spec.any || spec.any.some((permission) => me.permissions.includes(permission));
  const all = !spec.all || spec.all.every((permission) => me.permissions.includes(permission));
  return any && all;
}

/** Each check's viewport and theme: the full matrix, or two alternating checks per page for the subset. */
function variants(index: number): [Width, Theme][] {
  if (FULL) return (Object.keys(WIDTHS).map(Number) as Width[]).flatMap((width) => [[width, 'light'], [width, 'dark']] as [Width, Theme][]);
  return index % 2 === 0 ? [[390, 'light'], [1440, 'dark']] : [[390, 'dark'], [1440, 'light']];
}

interface Session {
  state: Awaited<ReturnType<BrowserContext['storageState']>>;
  me: Me;
  ids: Ids;
}

const sessions = new Map<Role, Session>();

async function openSession(browser: Browser, role: Role): Promise<Session> {
  const context = await browser.newContext();
  const page = await context.newPage();
  await signIn(page, role);
  const get = async <T,>(path: string) => (await (await page.request.get(path)).json()) as T;
  const me = await get<Me>('/api/auth/me');
  const requests = await get<{ items: { id: number }[] }>('/api/leave-requests?scope=mine&size=1');
  const departments = await get<{ id: number }[] | { items: { id: number }[] }>('/api/departments');
  const reports = await get<{ key: string }[]>('/api/reports');
  const ids: Ids = {
    leaveRequest: requests.items[0]?.id,
    employee: me.employeeId,
    department: (Array.isArray(departments) ? departments : departments.items)[0]?.id,
    report: reports[0]?.key,
  };
  const session = { state: await context.storageState(), me, ids };
  await context.close();
  return session;
}

/** Visible interactive elements without an accessible name, described for the failure message. */
async function unnamedControls(page: Page): Promise<string[]> {
  return page.evaluate(() => {
    const selector = 'button, a[href], input:not([type=hidden]), select, textarea, [role=button], [role=link], [role=tab], '
      + '[role=menuitem], [role=combobox], [role=checkbox], [role=switch], [role=radio], [role=option]';
    const text = (element: Element | null) => (element?.textContent ?? '').replace(/\s+/g, ' ').trim();
    const name = (element: HTMLElement): string => {
      const labelledBy = element.getAttribute('aria-labelledby');
      if (labelledBy) return labelledBy.split(/\s+/).map((id) => text(document.getElementById(id))).join(' ').trim();
      const label = element.getAttribute('aria-label') ?? element.getAttribute('title') ?? '';
      if (label.trim()) return label;
      const labels = 'labels' in element ? Array.from((element as HTMLInputElement).labels ?? []).map(text).join(' ') : '';
      if (element instanceof HTMLInputElement && ['submit', 'button', 'reset'].includes(element.type)) return element.value || labels;
      if (element instanceof HTMLInputElement || element instanceof HTMLSelectElement || element instanceof HTMLTextAreaElement) return labels;
      const images = Array.from(element.querySelectorAll('img[alt]')).map((image) => image.getAttribute('alt')).join(' ');
      return `${labels} ${text(element)} ${images}`.trim();
    };
    return Array.from(document.querySelectorAll<HTMLElement>(selector))
      .filter((element) => {
        const box = element.getBoundingClientRect();
        const style = getComputedStyle(element);
        return box.width > 0 && box.height > 0 && style.visibility !== 'hidden' && !element.closest('[aria-hidden=true], [inert]');
      })
      .filter((element) => !name(element))
      .map((element) => element.outerHTML.slice(0, 160));
  });
}

interface CheckInput {
  browser: Browser;
  state?: Session['state'];
  path: string;
  shot: string;
  width: Width;
  theme: Theme;
}

async function check({ browser, state, path, shot, width, theme }: CheckInput) {
  const context = await browser.newContext({
    storageState: state,
    viewport: { width, height: WIDTHS[width] },
    colorScheme: theme,
    reducedMotion: 'reduce',
  });
  await context.addInitScript(([key, value]) => window.localStorage.setItem(key, value), [THEME_KEY, theme] as const);
  // The browser clock follows the pinned server clock, so pages that compute "today" in the browser agree with it.
  await context.clock.install({ time: new Date(NOW) });
  const page = await context.newPage();
  const problems: string[] = [];
  page.on('console', (message) => {
    // The browser also logs every HTTP error response; those are judged by the response listener below.
    if (message.type() === 'error' && !message.text().startsWith('Failed to load resource')) problems.push(`console: ${message.text()}`);
  });
  page.on('pageerror', (error) => problems.push(`page error: ${error.message}`));
  page.on('requestfailed', (request) => problems.push(`request failed: ${request.url()} ${request.failure()?.errorText}`));
  page.on('response', (response) => {
    // Signed-out pages probe the session once; that 401 is the expected answer.
    const expected = !state && response.status() === 401 && response.url().endsWith('/api/auth/me');
    if (response.status() >= 400 && !expected) problems.push(`HTTP ${response.status()}: ${response.url()}`);
  });

  await page.goto(path);
  await page.waitForLoadState('networkidle');
  await expect(page.locator('h1').first()).toBeVisible();
  await expect(page.locator('[aria-busy="true"]')).toHaveCount(0);
  expect(await page.evaluate(() => document.documentElement.dataset.theme)).toBe(theme);

  const label = `${path} @ ${width}px ${theme}`;
  const overflow = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
  expect.soft(overflow, `${label}: horizontal overflow`).toBeLessThanOrEqual(0);

  const axe = await new AxeBuilder({ page }).withTags(AXE_TAGS).analyze();
  const violations = axe.violations.map((violation) =>
    `${violation.id} (${violation.impact}): ${violation.help}\n    ${violation.nodes.slice(0, 5).map((node) => node.target.join(' ')).join('\n    ')}`);
  expect.soft(violations, `${label}: axe violations`).toEqual([]);
  expect.soft(await unnamedControls(page), `${label}: controls without an accessible name`).toEqual([]);

  if (SHOTS_DIR) {
    mkdirSync(SHOTS_DIR, { recursive: true });
    await page.screenshot({ path: join(SHOTS_DIR, `${shot}-${width}-${theme}.png`), fullPage: true, animations: 'disabled' });
  }
  expect.soft(problems, `${label}: console errors and failed requests`).toEqual([]);
  await context.close();
}

// Each check opens its own context; tracing them all fills gigabytes of disk in the full matrix.
test.use({ trace: 'off' });

test.beforeAll(async ({ request, browser }) => {
  test.setTimeout(180_000);
  // A failed test restarts the worker; reset the database only once per run, which the runner's process id marks.
  // The previous worker's afterAll released the clock, so pin it again either way.
  const marker = join(test.info().project.outputDir, '.visual-a11y-reset');
  if (!existsSync(marker) || readFileSync(marker, 'utf8') !== String(process.ppid)) {
    await resetDemo(request, NOW);
    mkdirSync(test.info().project.outputDir, { recursive: true });
    writeFileSync(marker, String(process.ppid));
  } else {
    await setClock(request, NOW);
  }
  for (const role of ROLES) sessions.set(role, await openSession(browser, role));
});

test.afterAll(async ({ request }) => {
  await setClock(request, null);
});

test('[REQ-UI-07] [REQ-UI-08] sign-in page', async ({ browser }) => {
  for (const [width, theme] of variants(0)) await check({ browser, path: '/login', shot: 'login', width, theme });
});

for (const role of ROLES) {
  PAGES.forEach((spec, index) => {
    if (!FULL && spec.subset !== role) return;
    test(`[REQ-UI-07] [REQ-UI-08] ${role}: ${spec.name}`, async ({ browser }) => {
      test.setTimeout(FULL ? 600_000 : 90_000);
      const session = sessions.get(role)!;
      const path = spec.path(session.ids);
      test.skip(!mayOpen(spec, session.me) || !path, `${role} cannot open ${spec.name}`);
      for (const [width, theme] of variants(index)) {
        await check({ browser, state: session.state, path: path!, shot: `${spec.name}-${role}`, width, theme });
      }
    });
  });
}

test('[REQ-UI-08] keyboard: skip link first, focus trapped in the drawer, overlays return focus to their trigger', async ({ browser }) => {
  const context = await browser.newContext({ storageState: sessions.get('employee')!.state, viewport: { width: 390, height: 844 } });
  await context.clock.install({ time: new Date(NOW) });
  const page = await context.newPage();
  await page.goto('/');
  await expect(page.locator('h1')).toBeVisible();

  await page.keyboard.press('Tab');
  const skip = page.getByRole('link', { name: 'Skip to content' });
  await expect(skip).toBeFocused();
  await expect(skip).toBeInViewport();
  await page.keyboard.press('Enter');
  await expect(page.locator('main')).toBeFocused();

  const overlays: [Locator, Locator][] = [
    [page.getByRole('button', { name: 'Open navigation' }), page.getByRole('dialog', { name: 'Navigation' })],
    [page.getByRole('button', { name: /^Account menu/ }), page.getByRole('menu')],
    [page.getByRole('button', { name: /^Search/ }), page.getByRole('combobox', { name: 'Search pages, people and departments' })],
    [page.getByRole('button', { name: /^Notifications/ }), page.getByRole('dialog')],
  ];
  for (const [trigger, overlay] of overlays) {
    await trigger.focus();
    await page.keyboard.press('Enter');
    await expect(overlay).toBeVisible();
    await page.keyboard.press('Escape');
    await expect(overlay).toBeHidden();
    await expect(trigger).toBeFocused();
  }

  await page.getByRole('button', { name: 'Open navigation' }).click();
  const drawer = page.getByRole('dialog', { name: 'Navigation' });
  for (let step = 0; step < 25; step++) {
    await page.keyboard.press('Tab');
    expect(await drawer.evaluate((node) => node.contains(document.activeElement))).toBe(true);
  }
  await context.close();
});
