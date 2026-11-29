import { expect, test, type Page } from '@playwright/test';

import { demoPassword } from '../playwright.config';
import { accounts, resetDemo, setClock, signIn } from '../support/app';
import { apiGet, freeWeekdays, tabTo } from '../support/helpers';

// Tuesday 8 December 2026, 09:30 in Asia/Kolkata.
const NOW = '2026-12-08T04:00:00Z';
const LEAVE_LIST = /\/api\/leave-requests(\?.*)?$/;

test.describe.configure({ mode: 'serial' });

test.beforeAll(async ({ request }) => {
  test.setTimeout(180_000);
  await resetDemo(request, NOW);
});

test.afterAll(async ({ request }) => {
  await setClock(request, null);
});

async function requestCount(page: Page): Promise<number> {
  return (await apiGet<{ totalItems: number }>(page, '/api/leave-requests?scope=mine&size=1')).totalItems;
}

async function fillCasualLeave(page: Page, day: string) {
  await page.goto('/leave/apply');
  await page.getByRole('combobox', { name: /Leave type/ }).click();
  await page.getByRole('option', { name: /Casual leave/ }).click();
  await page.getByLabel(/Start date/).fill(day);
  await page.getByLabel(/End date/).fill(day);
  await page.getByLabel(/Reason/).fill('Personal errand in town');
  await expect(page.getByText('Ready to submit.')).toBeVisible();
}

test('[REQ-UI-06] [REQ-E2E-02] a failed load shows an error with Try again, which recovers', async ({ page }) => {
  await signIn(page, 'employee');
  await page.route(LEAVE_LIST, (route) => route.abort('internetdisconnected'));
  await page.goto('/leave');
  const table = page.getByRole('main');
  await expect(table.getByText('We could not reach the server. Check your connection and try again.')).toBeVisible();
  await expect(page.getByRole('list', { name: 'Leave balances' })).toBeVisible();

  await page.unroute(LEAVE_LIST);
  await page.getByRole('button', { name: 'Try again' }).click();
  const rows = page.getByRole('region', { name: 'My leave requests' }).getByRole('row');
  await expect(rows.filter({ hasText: 'Earned leave' }).first()).toBeVisible();
  await expect(page.getByRole('button', { name: 'Try again' })).toHaveCount(0);
});

test('[REQ-UI-10] [REQ-E2E-02] a session that expires mid-form returns to sign-in and back to the form', async ({ page }) => {
  await signIn(page, 'employee');
  const before = await requestCount(page);
  const [day] = await freeWeekdays(page, '2026-12-09', 1);
  await fillCasualLeave(page, day!);
  await page.context().clearCookies({ name: 'LDSESSION' });
  await page.getByRole('button', { name: 'Submit request' }).click();

  await expect(page).toHaveURL(/\/login\?expired=1&next=%2Fleave%2Fapply/);
  await expect(page.getByText('Your session has expired. Sign in again.')).toBeVisible();
  await page.getByLabel('Email').fill(accounts.employee);
  await page.getByLabel(/^Password/).fill(demoPassword);
  await page.getByRole('button', { name: 'Sign in' }).click();
  await expect(page).toHaveURL(/\/leave\/apply$/);
  await expect(page.getByRole('heading', { name: 'Apply for leave' })).toBeVisible();
  expect(await requestCount(page)).toBe(before);
});

test('[REQ-UI-05] [REQ-E2E-02] double-clicking Submit creates exactly one request', async ({ page }) => {
  await signIn(page, 'employee');
  const before = await requestCount(page);
  const [day] = await freeWeekdays(page, '2026-12-09', 1);
  const posts: string[] = [];
  page.on('request', (request) => {
    if (request.method() === 'POST' && new URL(request.url()).pathname === '/api/leave-requests') posts.push(request.url());
  });
  await fillCasualLeave(page, day!);
  await page.getByRole('button', { name: 'Submit request' }).dblclick();
  await expect(page).toHaveURL(/\/leave\/requests\/\d+$/);
  await page.waitForLoadState('networkidle');
  expect(posts).toHaveLength(1);
  expect(await requestCount(page)).toBe(before + 1);
});

test('[REQ-AUTH-06] [REQ-E2E-02] five wrong passwords lock the email out with a retry message', async ({ page }) => {
  const email = 'swati.pandey@meridian.example';
  await page.goto('/login');
  const attempt = async (password: string) => {
    await page.getByLabel('Email').fill(email);
    await page.getByLabel(/^Password/).fill(password);
    await page.getByRole('button', { name: 'Sign in' }).click();
  };
  for (let i = 1; i <= 5; i++) {
    await attempt(`Wrong-Password-${i}`);
    await expect(page.getByText('The email or password is incorrect.')).toBeVisible();
  }
  await attempt('Wrong-Password-6');
  await expect(page.getByText(/^Too many sign-in attempts\. Try again (in .+|later)\.$/)).toBeVisible();
  // The lock is per email, so even the right password is refused for now.
  await attempt(demoPassword);
  await expect(page.getByText(/^Too many sign-in attempts/)).toBeVisible();
  await expect(page).toHaveURL(/\/login/);
});

test('[REQ-UI-08] [REQ-UI-03] [REQ-E2E-01] the leave golden path works with the keyboard alone', async ({ page }) => {
  await page.goto('/login');
  await expect(page.getByLabel('Email')).toBeFocused();
  await page.keyboard.type(accounts.employee);
  await tabTo(page, 'input[autocomplete="current-password"]');
  await page.keyboard.type(demoPassword);
  await page.keyboard.press('Enter');
  await expect(page).not.toHaveURL(/\/login/);
  await expect(page.getByRole('navigation', { name: 'Main' }).first()).toBeVisible();
  const before = await requestCount(page);
  const [day] = await freeWeekdays(page, '2026-12-09', 1);

  await page.keyboard.press('ControlOrMeta+k');
  const search = page.getByRole('combobox', { name: 'Search pages, people and departments' });
  await expect(search).toBeFocused();
  await page.keyboard.type('Apply for leave');
  await page.keyboard.press('Enter');
  await expect(page).toHaveURL(/\/leave\/apply$/);
  await expect(page.getByRole('heading', { name: 'Apply for leave' })).toBeVisible();

  const type = page.getByRole('combobox', { name: /Leave type/ });
  await tabTo(page, 'button[role="combobox"]');
  await expect(type).toBeFocused();
  await page.keyboard.press('Enter');
  await expect(page.getByRole('listbox')).toBeVisible();
  const casual = page.getByRole('option', { name: /Casual leave/ });
  for (let i = 0; i < 6 && (await casual.getAttribute('data-highlighted')) === null; i++) await page.keyboard.press('ArrowUp');
  await expect(casual).toHaveAttribute('data-highlighted');
  await page.keyboard.press('Enter');
  await expect(type).toContainText('Casual leave');
  // The select hands focus back to its trigger after it closes; Tab before that would start from the page body.
  await expect(type).toBeFocused();

  await page.keyboard.press('Tab');
  await expect(page.getByLabel(/Start date/)).toBeFocused();
  const [year, month, date] = day!.split('-');
  await page.keyboard.type(await dateKeys(page, { day: date!, month: month!, year: year! }));
  await expect(page.getByLabel(/Start date/)).toHaveValue(day!);
  await expect(page.getByLabel(/End date/)).toHaveValue(day!);

  await tabTo(page, 'textarea');
  await page.keyboard.type('Visiting the passport office');
  await expect(page.getByText('Ready to submit.')).toBeVisible();
  await tabTo(page, 'button[type="submit"]');
  await page.keyboard.press('Enter');
  await expect(page).toHaveURL(/\/leave\/requests\/\d+$/);
  await expect(page.getByText('Leave request submitted', { exact: true })).toBeVisible();
  await expect(page.getByRole('heading', { level: 1 })).toContainText('Awaiting manager');
  expect(await requestCount(page)).toBe(before + 1);
});

/**
 * The keystrokes that enter a date in this browser's date inputs. Field order follows the operating system's locale
 * (day first on macOS en-IN, month first on Linux CI) and navigator.language does not reveal it, so the order is
 * measured by typing a probe date into a temporary input.
 */
async function dateKeys(page: Page, parts: { day: string; month: string; year: string }): Promise<string> {
  const returnFocus = await page.evaluateHandle(() => document.activeElement);
  await page.evaluate(() => {
    const probe = Object.assign(document.createElement('input'), { type: 'date', id: 'date-order-probe' });
    probe.style.position = 'fixed';
    document.body.append(probe);
  });
  await page.focus('#date-order-probe');
  await page.keyboard.type('01022026');
  const value = await page.inputValue('#date-order-probe');
  await page.evaluate(() => document.getElementById('date-order-probe')?.remove());
  await returnFocus.evaluate((element) => (element as HTMLElement | null)?.focus());
  return value === '2026-02-01' ? `${parts.day}${parts.month}${parts.year}` : `${parts.month}${parts.day}${parts.year}`;
}
