import { expect, type Browser, type Page } from '@playwright/test';

import { signIn, type Account } from './app';

/** The CSRF token the app would send, read from the page's cookie jar. */
export async function xsrf(page: Page): Promise<string> {
  const cookies = await page.context().cookies();
  return cookies.find((cookie) => cookie.name === 'XSRF-TOKEN')?.value ?? '';
}

/** A state-changing API call made as the signed-in user, with the X-XSRF-TOKEN header like the app sends it. */
export async function apiPost(page: Page, path: string, data?: unknown) {
  return page.request.post(path, { data: data ?? {}, headers: { 'X-XSRF-TOKEN': await xsrf(page) } });
}

export async function apiGet<T>(page: Page, path: string): Promise<T> {
  const response = await page.request.get(path);
  expect(response.status(), `GET ${path}`).toBe(200);
  return (await response.json()) as T;
}

/** A page in its own browser context, signed in as {@code account}, so several people can act side by side. */
export async function pageAs(browser: Browser, account: Account): Promise<Page> {
  const context = await browser.newContext();
  const page = await context.newPage();
  await signIn(page, account);
  return page;
}

/** Signs the current page out (by dropping its cookies) and in again as someone else. */
export async function switchTo(page: Page, account: Account) {
  await page.context().clearCookies();
  await signIn(page, account);
}

interface LeaveItem {
  id: number;
  startDate: string;
  endDate: string;
  status: string;
}

interface LeaveDetail extends LeaveItem {
  version: number;
  days: number;
}

/** Working days (Monday to Friday, no holiday) in the given month on or after {@code from} with none of the user's live leave. */
export async function freeWeekdays(page: Page, from: string, count: number): Promise<string[]> {
  const mine = await apiGet<{ items: LeaveItem[] }>(page, '/api/leave-requests?scope=mine&size=100');
  const holidays = await apiGet<{ date: string }[]>(page, `/api/holidays?year=${from.slice(0, 4)}`);
  const live = mine.items.filter((r) => !r.status.startsWith('REJECTED') && r.status !== 'CANCELLED');
  const days: string[] = [];
  const date = new Date(`${from}T00:00:00Z`);
  while (days.length < count && date.getUTCFullYear() === Number(from.slice(0, 4))) {
    const iso = date.toISOString().slice(0, 10);
    const weekday = date.getUTCDay();
    const taken = holidays.some((h) => h.date === iso) || live.some((r) => r.startDate <= iso && iso <= r.endDate);
    if (weekday >= 1 && weekday <= 5 && !taken) days.push(iso);
    date.setUTCDate(date.getUTCDate() + 1);
  }
  expect(days, `free weekdays from ${from}`).toHaveLength(count);
  return days;
}

export interface Balance {
  leaveType: { id: number; code: string; name: string };
  allocated: number;
  used: number;
  pending: number;
  available: number | null;
}

export async function balanceOf(page: Page, code: string, employeeId?: number): Promise<Balance> {
  const path = employeeId === undefined ? '/api/leave-balances/me' : `/api/leave-balances?employeeId=${employeeId}`;
  const balances = await apiGet<Balance[]>(page, path);
  const balance = balances.find((b) => b.leaveType.code === code);
  expect(balance, `${code} balance`).toBeDefined();
  return balance!;
}

/** The "available" figure on the My leave balance card for a leave type, as the employee sees it. */
export async function shownAvailable(page: Page, typeName: string): Promise<number> {
  await page.goto('/leave');
  const card = page.getByRole('list', { name: 'Leave balances' }).getByRole('listitem').filter({ hasText: typeName });
  await expect(card).toContainText('days available');
  const text = (await card.textContent()) ?? '';
  return Number(text.match(/([\d.]+)\s*of\s*[\d.]+/)?.[1]);
}

export async function leaveTypeId(page: Page, code: string): Promise<number> {
  const types = await apiGet<{ id: number; code: string }[]>(page, '/api/leave-types');
  return types.find((type) => type.code === code)!.id;
}

/** Submits a leave request through the API (test set-up); returns its id. */
export async function submitLeave(page: Page, code: string, start: string, end = start, session = 'FULL_DAY'): Promise<number> {
  const response = await apiPost(page, '/api/leave-requests', {
    leaveTypeId: await leaveTypeId(page, code),
    startDate: start,
    endDate: end,
    session,
    reason: 'End-to-end test request',
  });
  expect(response.status(), await response.text()).toBe(201);
  return ((await response.json()) as LeaveDetail).id;
}

export async function leaveDetail(page: Page, id: number): Promise<LeaveDetail> {
  return apiGet<LeaveDetail>(page, `/api/leave-requests/${id}`);
}

/** Approves (or rejects) a request through the API as the page's user, with the current version. */
export async function decide(page: Page, id: number, action: 'approve' | 'reject', remarks?: string) {
  const { version } = await leaveDetail(page, id);
  const response = await apiPost(page, `/api/leave-requests/${id}/${action}`, { version, remarks: remarks ?? null });
  expect(response.status(), await response.text()).toBe(200);
}

export async function employeeIdByName(page: Page, name: string): Promise<number> {
  const found = await apiGet<{ items: { id: number; name: string }[] }>(page, `/api/employees?q=${encodeURIComponent(name)}`);
  const match = found.items.find((item) => item.name === name);
  expect(match, `employee ${name}`).toBeDefined();
  return match!.id;
}

/** Presses Tab until the focused element satisfies {@code selector}, as a keyboard user would. */
export async function tabTo(page: Page, selector: string, maxPresses = 40) {
  for (let i = 0; i < maxPresses; i++) {
    if (await page.evaluate((s) => document.activeElement?.matches(s) ?? false, selector)) return;
    await page.keyboard.press('Tab');
  }
  throw new Error(`Focus never reached ${selector}`);
}
