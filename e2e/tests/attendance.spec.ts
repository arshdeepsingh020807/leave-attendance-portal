import { expect, test } from '@playwright/test';

import { resetDemo, setClock, signIn } from '../support/app';
import { apiGet, apiPost, pageAs } from '../support/helpers';

// Tuesday 1 December 2026, 09:50 in Asia/Kolkata: after the 09:30 start and its 15 minutes of grace.
const LATE = '2026-12-01T04:20:00Z';
const TODAY = 'Tuesday, 1 December 2026';

const formatDate = (iso: string) =>
  new Intl.DateTimeFormat('en-IN', { day: 'numeric', month: 'short', year: 'numeric' }).format(new Date(`${iso}T00:00:00`));

interface Correction {
  id: number;
  workDate: string;
  status: string;
}

interface Day {
  date: string;
  status: string;
  checkIn: string | null;
  checkOut: string | null;
}

test.describe.configure({ mode: 'serial' });

test.beforeAll(async ({ request }) => {
  test.setTimeout(180_000);
  await resetDemo(request, LATE);
});

test.afterAll(async ({ request }) => {
  await setClock(request, null);
});

test('[REQ-ATT-03] [REQ-ATT-02] [REQ-ATT-10] a late check-in is flagged and a second check-in is refused', async ({ page }) => {
  await signIn(page, 'employee');
  await page.goto('/attendance');
  // A second tab opened before checking in still offers the button.
  const stale = await page.context().newPage();
  await stale.goto('/attendance');
  const today = page.getByRole('region', { name: TODAY });
  await today.getByRole('button', { name: 'Check in' }).click();
  await expect(page.getByText('This counts as a late arrival.', { exact: true })).toBeVisible();
  await expect(today.getByText('09:50')).toBeVisible();
  await expect(today.getByText('Late', { exact: true })).toBeVisible();
  await expect(today.getByRole('button', { name: 'Check out' })).toBeVisible();

  const staleToday = stale.getByRole('region', { name: TODAY });
  await staleToday.getByRole('button', { name: 'Check in' }).click();
  await expect(stale.getByText('You have already checked in today', { exact: true })).toBeVisible();
  await expect(staleToday.getByRole('button', { name: 'Check out' })).toBeVisible();
  await expect(staleToday.getByRole('button', { name: 'Check in' })).toHaveCount(0);

  const again = await apiPost(page, '/api/attendance/check-in');
  expect(again.status()).toBe(409);
  expect((await again.json()).code).toBe('ALREADY_CHECKED_IN');
  const record = await apiGet<{ record: { checkIn: string; late: boolean } }>(page, '/api/attendance/me/today');
  expect(record.record.late).toBe(true);
  expect(Date.parse(record.record.checkIn)).toBe(Date.parse(LATE));
});

test('[REQ-ATT-02] check-out without a check-in is refused', async ({ page }) => {
  await signIn(page, 'manager');
  const today = await apiGet<{ record: unknown }>(page, '/api/attendance/me/today');
  expect(today.record).toBeNull();
  const response = await apiPost(page, '/api/attendance/check-out');
  expect(response.status()).toBe(409);
  expect((await response.json()).code).toBe('NOT_CHECKED_IN');
  await page.goto('/attendance');
  await expect(page.getByRole('region', { name: TODAY }).getByRole('button', { name: 'Check out' })).toHaveCount(0);
});

test('[REQ-ATT-07] [REQ-ATT-05] HR approves correction requests and the records are updated', async ({ page, browser }) => {
  await signIn(page, 'employee');
  const mine = await apiGet<{ items: Correction[] }>(page, '/api/attendance-corrections/mine');
  const seeded = mine.items.find((item) => item.status === 'PENDING');
  expect(seeded, 'the demo employee has a pending correction').toBeDefined();
  const month = await apiGet<{ days: Day[] }>(page, '/api/attendance/me?month=2026-11');
  expect(month.days.find((day) => day.date === seeded!.workDate)?.status).toBe('MISSING_CHECKOUT');
  // The last working day of November with a completed record, to correct its times.
  const target = month.days.filter((day) => day.checkOut && day.date !== seeded!.workDate).at(-1)!;

  await page.goto('/attendance');
  await page.getByRole('button', { name: 'Request correction' }).click();
  const dialog = page.getByRole('dialog', { name: 'Request an attendance correction' });
  await dialog.getByLabel(/^Date/).fill(seeded!.workDate);
  await dialog.getByLabel(/Check-in time/).fill('09:20');
  await dialog.getByLabel(/Check-out time/).fill('18:40');
  await dialog.getByLabel(/^Reason/).fill('Forgot to check out again.');
  await dialog.getByRole('button', { name: 'Submit request' }).click();
  await expect(dialog.getByRole('alert').filter({ hasText: /already|pending/i })).toBeVisible();
  await dialog.getByLabel(/^Date/).fill(target.date);
  await dialog.getByRole('button', { name: 'Submit request' }).click();
  await expect(dialog).toBeHidden();
  await expect(page.getByText('Correction requested', { exact: true })).toBeVisible();

  const hr = await pageAs(browser, 'hr2');
  await hr.goto('/attendance/corrections?tab=review');
  const queue = hr.getByRole('region', { name: 'Corrections to review' });
  for (const date of [seeded!.workDate, target.date]) {
    const row = queue.getByRole('row').filter({ hasText: 'Aarav Patel' }).filter({ hasText: formatDate(date) });
    await row.getByRole('button', { name: 'Approve correction for Aarav Patel' }).click();
    const review = hr.getByRole('dialog', { name: 'Approve correction' });
    await review.getByRole('button', { name: 'Approve' }).click();
    await expect(review).toBeHidden();
    await expect(row).toHaveCount(0);
  }
  await hr.context().close();

  const after = await apiGet<{ days: Day[] }>(page, '/api/attendance/me?month=2026-11');
  const fixed = after.days.find((day) => day.date === seeded!.workDate)!;
  expect(fixed.status).not.toBe('MISSING_CHECKOUT');
  expect(fixed.checkOut).not.toBeNull();
  const corrected = after.days.find((day) => day.date === target.date)!;
  expect(Date.parse(corrected.checkIn!)).toBe(Date.parse(`${target.date}T09:20:00+05:30`));
  expect(Date.parse(corrected.checkOut!)).toBe(Date.parse(`${target.date}T18:40:00+05:30`));
  expect(corrected.status).toBe('PRESENT');

  await page.goto('/attendance/corrections');
  const table = page.getByRole('region', { name: 'My correction requests' });
  await expect(table.getByRole('row').filter({ hasText: formatDate(target.date) })).toContainText('Approved');
  await expect(table.getByRole('row').filter({ hasText: formatDate(seeded!.workDate) }).first()).toContainText('Approved');
});

test('[REQ-ATT-08] [REQ-RBAC-03] managers see their team attendance; employees cannot', async ({ page, browser }) => {
  const manager = await pageAs(browser, 'manager');
  await manager.goto('/attendance/team');
  await expect(manager.getByRole('heading', { name: 'Team attendance' })).toBeVisible();
  const row = manager.getByRole('region', { name: 'Team members' }).getByRole('row').filter({ hasText: 'Aarav Patel' });
  await expect(row).toContainText('09:50');
  await expect(row).toContainText('Late');
  await expect(manager.getByRole('region', { name: 'Team members' })).not.toContainText('Neeraj Agarwal');
  await manager.context().close();

  await signIn(page, 'employee');
  await page.goto('/attendance/team');
  await expect(page.getByRole('heading', { name: 'You do not have access to this page' })).toBeVisible();
  await expect(page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'Team attendance' })).toHaveCount(0);
  expect((await page.request.get('/api/attendance/team')).status()).toBe(403);
});
