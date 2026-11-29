import { expect, test, type Page } from '@playwright/test';

import { resetDemo, setClock, signIn } from '../support/app';

// Tuesday 1 December 2026 in Asia/Kolkata (UTC+05:30).
const MORNING = '2026-12-01T03:45:00Z'; // 09:15
const EVENING = '2026-12-01T13:15:00Z'; // 18:45

test.describe.configure({ mode: 'serial' });

test.beforeAll(async ({ request }) => {
  test.setTimeout(180_000);
  await resetDemo(request, MORNING);
});

test.afterAll(async ({ request }) => {
  await setClock(request, null);
});

/** Two consecutive weekdays in December 2026, after the 2nd, with no holiday and none of the employee's leave. */
async function freeDays(page: Page): Promise<[string, string]> {
  const mine = await (await page.request.get('/api/leave-requests?scope=mine&size=100')).json() as {
    items: { startDate: string; endDate: string; status: string }[];
  };
  const holidays = await (await page.request.get('/api/holidays?year=2026')).json() as { date: string }[];
  const taken = (day: string) =>
    holidays.some((holiday) => holiday.date === day) ||
    mine.items.some((r) => !r.status.startsWith('REJECTED') && r.status !== 'CANCELLED' && r.startDate <= day && day <= r.endDate);
  for (let date = 3; date < 31; date++) {
    const first = `2026-12-${String(date).padStart(2, '0')}`;
    const second = `2026-12-${String(date + 1).padStart(2, '0')}`;
    const weekday = new Date(`${first}T00:00:00Z`).getUTCDay();
    if (weekday >= 1 && weekday <= 4 && !taken(first) && !taken(second)) return [first, second];
  }
  throw new Error('No two free consecutive weekdays in December 2026');
}

async function casualAvailable(page: Page): Promise<number> {
  await page.goto('/leave');
  const card = page.getByRole('list', { name: 'Leave balances' }).getByRole('listitem').filter({ hasText: 'Casual leave' });
  const text = (await card.textContent()) ?? '';
  return Number(text.match(/([\d.]+)\s*of\s*[\d.]+/)?.[1]);
}

test('[REQ-E2E-01] [REQ-ATT-01] employee checks in and out with server time', async ({ page, request }) => {
  await signIn(page, 'employee');
  await page.goto('/attendance');
  const today = page.getByRole('region', { name: 'Tuesday, 1 December 2026' });
  await today.getByRole('button', { name: 'Check in' }).click();
  await expect(today.getByRole('button', { name: 'Check out' })).toBeVisible();
  await expect(today.getByText('09:15')).toBeVisible();

  await setClock(request, EVENING);
  await page.reload();
  await today.getByRole('button', { name: 'Check out' }).click();
  const confirm = page.getByRole('alertdialog', { name: 'Check out for today?' });
  await expect(confirm).not.toContainText('early departure');
  await confirm.getByRole('button', { name: 'Check out' }).click();
  await expect(today.getByText('18:45')).toBeVisible();
  await expect(today.getByText('09:30:00')).toBeVisible();
  await expect(today.getByText('Present')).toBeVisible();
});

test('[REQ-E2E-01] [REQ-LV-04] leave goes through manager and HR approval and updates everything', async ({ page }) => {
  await signIn(page, 'employee');
  const before = await casualAvailable(page);

  const [start, end] = await freeDays(page);
  await page.goto('/leave/apply');
  await page.getByRole('combobox', { name: /Leave type/ }).click();
  await page.getByRole('option', { name: /Casual leave/ }).click();
  await page.getByLabel(/Start date/).fill(start);
  await page.getByLabel(/End date/).fill(end);
  await page.getByLabel(/Reason/).fill('Sister’s wedding in Pune');
  await expect(page.getByText(/This request uses/)).toBeVisible();
  await expect(page.getByText('2 days', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Submit request' }).click();
  await expect(page).toHaveURL(/\/leave\/requests\/\d+$/);
  const requestUrl = page.url();
  await expect(page.getByText(/awaiting manager|pending manager/i).first()).toBeVisible();

  await page.context().clearCookies();
  await signIn(page, 'manager');
  await page.goto('/approvals');
  await page.getByRole('button', { name: 'Approve request from Aarav Patel' }).click();
  await expect(page.getByRole('button', { name: 'Approve request from Aarav Patel' })).toHaveCount(0);

  await page.context().clearCookies();
  await signIn(page, 'hr');
  await page.goto('/approvals');
  await page.getByRole('button', { name: 'Approve request from Aarav Patel' }).click();
  await expect(page.getByRole('button', { name: 'Approve request from Aarav Patel' })).toHaveCount(0);

  await page.context().clearCookies();
  await signIn(page, 'employee');
  await page.goto(requestUrl);
  await expect(page.getByText(/^Approved$/).first()).toBeVisible();

  await page.goto('/notifications');
  await expect(page.getByText(/approved/i).first()).toBeVisible();

  expect(await casualAvailable(page)).toBe(before - 2);

  await page.goto('/calendar');
  await expect(page.getByRole('heading', { name: 'December 2026' })).toBeVisible();
  await expect(page.getByRole('main').getByText(/Casual leave/).first()).toBeVisible();

  const csv = await page.request.get('/api/reports/leave-utilisation?month=2026-12&format=csv');
  expect(csv.status()).toBe(200);
  expect(csv.headers()['content-disposition']).toContain('leavedesk-leave-utilisation-2026-12.csv');
  const casualRow = (await csv.text()).split('\r\n').find((line) => line.includes('Casual leave'));
  expect(casualRow).toMatch(/,2\.00,/);
});
