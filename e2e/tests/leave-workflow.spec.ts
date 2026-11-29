import { expect, test, type Page } from '@playwright/test';

import { resetDemo, setClock, signIn } from '../support/app';
import {
  apiGet,
  apiPost,
  balanceOf,
  decide,
  freeWeekdays,
  leaveDetail,
  pageAs,
  shownAvailable,
  submitLeave,
} from '../support/helpers';

// Tuesday 8 December 2026, 09:30 in Asia/Kolkata.
const NOW = '2026-12-08T04:00:00Z';

test.describe.configure({ mode: 'serial' });

let days: string[] = [];
const nextDay = () => {
  const day = days.shift();
  if (!day) throw new Error('Ran out of free days');
  return day;
};

test.beforeAll(async ({ request, browser }) => {
  test.setTimeout(180_000);
  await resetDemo(request, NOW);
  const employee = await pageAs(browser, 'employee');
  days = await freeWeekdays(employee, '2026-12-09', 8);
  await employee.context().close();
});

test.afterAll(async ({ request }) => {
  await setClock(request, null);
});

/** Applies for leave through the form and returns the new request's id. */
async function apply(page: Page, type: string, start: string, end = start, session?: string): Promise<number> {
  await page.goto('/leave/apply');
  await page.getByRole('combobox', { name: /Leave type/ }).click();
  await page.getByRole('option', { name: new RegExp(type) }).click();
  await page.getByLabel(/Start date/).fill(start);
  await page.getByLabel(/End date/).fill(end);
  if (session) await page.getByRole('radio', { name: session }).check();
  await page.getByLabel(/Reason/).fill('Family commitment at home');
  await expect(page.getByText('Ready to submit.')).toBeVisible();
  await page.getByRole('button', { name: 'Submit request' }).click();
  await expect(page).toHaveURL(/\/leave\/requests\/\d+$/);
  return Number(page.url().split('/').pop());
}

/** Opens the request page and completes the approve or reject dialog. */
async function actOnPage(page: Page, id: number, action: 'Approve' | 'Reject', remarks?: string) {
  await page.goto(`/leave/requests/${id}`);
  await page.getByRole('button', { name: action, exact: true }).click();
  const dialog = page.getByRole('dialog', { name: `${action} leave` });
  if (remarks) await dialog.getByRole('textbox').fill(remarks);
  await dialog.getByRole('button', { name: action, exact: true }).click();
  await expect(dialog).toBeHidden();
}

test('[REQ-WF-01] [REQ-WF-04] [REQ-LV-07] [REQ-E2E-02] manager rejection needs remarks and releases the reserved days', async ({ page, browser }) => {
  await signIn(page, 'employee');
  const before = await shownAvailable(page, 'Casual leave');
  const id = await apply(page, 'Casual leave', nextDay());
  expect(await shownAvailable(page, 'Casual leave')).toBe(before - 1);

  const manager = await pageAs(browser, 'manager');
  await manager.goto(`/leave/requests/${id}`);
  await manager.getByRole('button', { name: 'Reject', exact: true }).click();
  const dialog = manager.getByRole('dialog', { name: 'Reject leave' });
  await dialog.getByRole('button', { name: 'Reject', exact: true }).click();
  await expect(dialog.getByText('Enter the reason for rejecting (at least 3 characters).')).toBeVisible();
  expect((await leaveDetail(manager, id)).status).toBe('PENDING_MANAGER');
  await dialog.getByLabel(/Reason for rejecting/).fill('Release planning needs the whole team that week.');
  await dialog.getByRole('button', { name: 'Reject', exact: true }).click();
  await expect(dialog).toBeHidden();
  await manager.context().close();

  await page.goto(`/leave/requests/${id}`);
  await expect(page.getByRole('heading', { level: 1 })).toContainText('Rejected by manager');
  await expect(page.getByText('Rejected by Priya Sharma (manager)')).toBeVisible();
  await expect(page.getByText('“Release planning needs the whole team that week.”')).toBeVisible();
  expect(await shownAvailable(page, 'Casual leave')).toBe(before);
});

test('[REQ-WF-03] [REQ-LV-07] [REQ-E2E-02] HR rejects a request the manager approved', async ({ page, browser }) => {
  await signIn(page, 'employee');
  const before = await shownAvailable(page, 'Casual leave');
  const id = await apply(page, 'Casual leave', nextDay());

  const manager = await pageAs(browser, 'manager');
  await actOnPage(manager, id, 'Approve');
  await expect(manager.getByRole('heading', { level: 1 })).toContainText('Awaiting HR');
  await manager.context().close();

  const hr = await pageAs(browser, 'hr2');
  await actOnPage(hr, id, 'Reject', 'Year-end freeze on casual leave.');
  await hr.context().close();

  await page.goto(`/leave/requests/${id}`);
  await expect(page.getByRole('heading', { level: 1 })).toContainText('Rejected by HR');
  await expect(page.getByText('Approved by Priya Sharma (manager)')).toBeVisible();
  await expect(page.getByText('Rejected by Sanjay Verma (HR)')).toBeVisible();
  await expect(page.getByText('“Year-end freeze on casual leave.”')).toBeVisible();
  expect(await shownAvailable(page, 'Casual leave')).toBe(before);
});

test('[REQ-LV-13] [REQ-LV-07] [REQ-E2E-02] the employee cancels a pending request from My leave', async ({ page }) => {
  await signIn(page, 'employee');
  const before = await shownAvailable(page, 'Casual leave');
  const id = await apply(page, 'Casual leave', nextDay());
  expect(await shownAvailable(page, 'Casual leave')).toBe(before - 1);

  await page.getByRole('button', { name: `Actions for request ${id}` }).click();
  await page.getByRole('menuitem', { name: 'Cancel request' }).click();
  await page.getByRole('alertdialog', { name: 'Cancel this leave request?' }).getByRole('button', { name: 'Cancel request' }).click();
  await expect(page.getByRole('alertdialog')).toBeHidden();
  expect((await leaveDetail(page, id)).status).toBe('CANCELLED');
  expect(await shownAvailable(page, 'Casual leave')).toBe(before);
});

test('[REQ-LV-13] [REQ-LV-07] [REQ-E2E-02] cancelling approved future leave reverses the deduction', async ({ page, browser }) => {
  await signIn(page, 'employee');
  const before = await balanceOf(page, 'CL');
  const id = await submitLeave(page, 'CL', nextDay());
  const manager = await pageAs(browser, 'manager');
  await decide(manager, id, 'approve');
  await manager.context().close();
  const hr = await pageAs(browser, 'hr');
  await decide(hr, id, 'approve');
  await hr.context().close();
  const approved = await balanceOf(page, 'CL');
  expect(approved.used).toBe(before.used + 1);
  expect(approved.available).toBe(before.available! - 1);

  await page.goto(`/leave/requests/${id}`);
  await expect(page.getByRole('heading', { level: 1 })).toContainText('Approved');
  await page.getByRole('button', { name: 'Cancel request' }).click();
  const dialog = page.getByRole('dialog', { name: 'Cancel this leave request?' });
  await dialog.getByRole('textbox').fill('Plans changed.');
  await dialog.getByRole('button', { name: 'Cancel request' }).click();
  await expect(page.getByRole('heading', { level: 1 })).toContainText('Cancelled');
  const after = await balanceOf(page, 'CL');
  expect(after.used).toBe(before.used);
  expect(after.available).toBe(before.available);
  expect(await shownAvailable(page, 'Casual leave')).toBe(before.available);
});

test('[REQ-RBAC-04] [REQ-WF-03] an HR user never sees or approves their own request', async ({ browser }) => {
  // Sanjay Verma (hr2) is HR and reports to Neha Kapoor (hr), who approves the manager stage.
  const hr2 = await pageAs(browser, 'hr2');
  const [day] = await freeWeekdays(hr2, '2026-12-09', 1);
  const id = await submitLeave(hr2, 'CL', day!);
  const hr = await pageAs(browser, 'hr');
  await decide(hr, id, 'approve');
  expect((await leaveDetail(hr, id)).status).toBe('PENDING_HR');

  const queue = await apiGet<{ items: { request: { id: number } }[] }>(hr2, '/api/approvals/queue');
  expect(queue.items.map((item) => item.request.id)).not.toContain(id);
  await hr2.goto('/approvals');
  await expect(hr2.getByRole('heading', { name: 'Approvals' })).toBeVisible();
  await expect(hr2.getByRole('button', { name: 'Approve request from Sanjay Verma' })).toHaveCount(0);

  const { version } = await leaveDetail(hr2, id);
  const self = await apiPost(hr2, `/api/leave-requests/${id}/approve`, { version });
  expect(self.status()).toBe(403);
  expect((await self.json()).code).toBe('SELF_APPROVAL');
  // The manager-stage approver cannot also complete the HR stage.
  const twice = await apiPost(hr, `/api/leave-requests/${id}/approve`, { version });
  expect(twice.status()).toBe(403);
  expect((await leaveDetail(hr, id)).status).toBe('PENDING_HR');
  await hr.context().close();
  await hr2.context().close();
});

test('[REQ-WF-05] [REQ-WF-02] HR cannot skip the manager stage', async ({ browser }) => {
  const employee = await pageAs(browser, 'employee');
  const id = await submitLeave(employee, 'CL', nextDay());
  const hr = await pageAs(browser, 'hr2');
  const { version } = await leaveDetail(hr, id);
  const skip = await apiPost(hr, `/api/leave-requests/${id}/approve`, { version });
  expect(skip.status()).toBe(409);
  expect((await skip.json()).code).toBe('INVALID_TRANSITION');
  await hr.goto(`/leave/requests/${id}`);
  await expect(hr.getByRole('heading', { level: 1 })).toContainText('Awaiting manager');
  await expect(hr.getByRole('button', { name: 'Approve', exact: true })).toHaveCount(0);
  expect((await leaveDetail(employee, id)).status).toBe('PENDING_MANAGER');
  await hr.context().close();
  await employee.context().close();
});

test('[REQ-WF-06] [REQ-LV-16] [REQ-E2E-02] approving the same request in two tabs deducts the balance once', async ({ browser }) => {
  const employee = await pageAs(browser, 'employee');
  const before = await balanceOf(employee, 'CL');
  const id = await submitLeave(employee, 'CL', nextDay());
  const manager = await pageAs(browser, 'manager');
  await decide(manager, id, 'approve');
  await manager.context().close();

  const first = await pageAs(browser, 'hr');
  const second = await first.context().newPage();
  await first.goto(`/leave/requests/${id}`);
  await second.goto(`/leave/requests/${id}`);
  await expect(second.getByRole('button', { name: 'Approve', exact: true })).toBeVisible();

  await actOnPage(first, id, 'Approve');
  await expect(first.getByRole('heading', { level: 1 })).toContainText('Approved');

  await second.getByRole('button', { name: 'Approve', exact: true }).click();
  await second.getByRole('dialog', { name: 'Approve leave' }).getByRole('button', { name: 'Approve', exact: true }).click();
  await expect(second.getByText(/Reload to see the latest version before acting again\./)).toBeVisible();
  await second.getByRole('button', { name: 'Reload request' }).click();
  await expect(second.getByRole('heading', { level: 1 })).toContainText('Approved');
  await expect(second.getByText(/^Approved by Neha Kapoor/)).toHaveCount(1);
  await first.context().close();

  const after = await balanceOf(employee, 'CL');
  expect(after.used).toBe(before.used + 1);
  expect(after.available).toBe(before.available! - 1);
  expect(after.pending).toBe(before.pending);
  await employee.context().close();
});

test('[REQ-LV-03] [REQ-LV-04] a half day counts 0.5', async ({ page }) => {
  await signIn(page, 'employee');
  const before = await shownAvailable(page, 'Casual leave');
  const day = nextDay();
  await page.goto('/leave/apply');
  await page.getByRole('combobox', { name: /Leave type/ }).click();
  await page.getByRole('option', { name: /Casual leave/ }).click();
  await page.getByLabel(/Start date/).fill(day);
  await page.getByLabel(/End date/).fill(day);
  await page.getByRole('radio', { name: 'First half (morning)' }).check();
  await expect(page.getByText('0.5 days', { exact: true })).toBeVisible();
  await page.getByLabel(/Reason/).fill('Bank appointment in the morning');
  await page.getByRole('button', { name: 'Submit request' }).click();
  await expect(page).toHaveURL(/\/leave\/requests\/\d+$/);
  await expect(page.getByText('0.5 days · First half (morning)')).toBeVisible();
  expect(await shownAvailable(page, 'Casual leave')).toBe(before - 0.5);
});

test('[REQ-LV-05] [REQ-E2E-02] dates that overlap existing leave cannot be submitted', async ({ page }) => {
  await signIn(page, 'employee');
  const mine = await apiGet<{ items: { startDate: string; status: string }[] }>(page, '/api/leave-requests?scope=mine&status=APPROVED&size=100');
  const upcoming = mine.items.find((item) => item.startDate > '2026-12-08');
  expect(upcoming, 'the demo employee has approved leave ahead').toBeDefined();
  await page.goto('/leave/apply');
  await page.getByRole('combobox', { name: /Leave type/ }).click();
  await page.getByRole('option', { name: /Casual leave/ }).click();
  await page.getByLabel(/Start date/).fill(upcoming!.startDate);
  await page.getByLabel(/End date/).fill(upcoming!.startDate);
  await page.getByLabel(/Reason/).fill('Overlapping request');
  await expect(page.getByText('These dates overlap another leave request that is pending or approved.')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Submit request' })).toBeDisabled();
});

test('[REQ-LV-06] [REQ-E2E-02] more casual leave than available is blocked before submitting', async ({ page, browser }) => {
  await signIn(page, 'employee');
  const balance = await balanceOf(page, 'CL');
  // HR leaves the employee exactly one day, so a two-day request is short by one.
  const hr = await pageAs(browser, 'hr');
  const me = await apiGet<{ employeeId: number }>(page, '/api/auth/me');
  const adjust = await apiPost(hr, '/api/leave-balances/adjustments', {
    employeeId: me.employeeId,
    leaveTypeId: balance.leaveType.id,
    year: 2026,
    amount: 1 - balance.available!,
    note: 'End-to-end test: leave one day of casual leave',
  });
  expect(adjust.status(), await adjust.text()).toBe(201);
  await hr.context().close();
  expect(await shownAvailable(page, 'Casual leave')).toBe(1);

  const [start, end] = await freeWeekdays(page, '2026-12-28', 2);
  await page.goto('/leave/apply');
  await page.getByRole('combobox', { name: /Leave type/ }).click();
  await page.getByRole('option', { name: /Casual leave/ }).click();
  await page.getByLabel(/Start date/).fill(start!);
  await page.getByLabel(/End date/).fill(end!);
  await page.getByLabel(/Reason/).fill('Trip home');
  await expect(page.getByText(/You have 1(\.00)? days of Casual leave available; this request needs 2(\.00)?\./)).toBeVisible();
  await expect(page.getByText('Resolve the problems shown to submit.')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Submit request' })).toBeDisabled();
});
