import { expect, type APIRequestContext, type Page } from '@playwright/test';

import { demoPassword } from '../playwright.config';

export const accounts = {
  admin: 'admin@meridian.example',
  hr: 'hr@meridian.example',
  hr2: 'hr2@meridian.example',
  manager: 'manager@meridian.example',
  employee: 'employee@meridian.example',
} as const;

export type Account = keyof typeof accounts;

/** CSRF-protected POST to the test hooks, the same way the app sends state-changing requests. */
async function post(request: APIRequestContext, path: string, data: unknown) {
  await request.get('/api/auth/csrf');
  const state = await request.storageState();
  const token = state.cookies.find((cookie) => cookie.name === 'XSRF-TOKEN')?.value ?? '';
  const response = await request.post(path, { data, headers: { 'X-XSRF-TOKEN': token } });
  expect(response.status(), `${path} → ${response.status()}`).toBe(204);
}

/** Restores the demo organisation with the server clock pinned to {@code now} (or real time). */
export async function resetDemo(request: APIRequestContext, now?: string) {
  await post(request, '/api/test/reset', { seedDemo: true, now: now ?? null });
}

export async function setClock(request: APIRequestContext, now: string | null) {
  await post(request, '/api/test/clock', { now });
}

export async function signIn(page: Page, account: Account) {
  await page.goto('/login');
  await page.getByLabel('Email').fill(accounts[account]);
  await page.getByLabel(/^Password/).fill(demoPassword);
  await page.getByRole('button', { name: 'Sign in' }).click();
  await expect(page).not.toHaveURL(/\/login/);
}

export async function signOut(page: Page) {
  await page.getByRole('button', { name: /account menu|profile/i }).click();
  await page.getByRole('menuitem', { name: 'Sign out' }).click();
  await expect(page).toHaveURL(/\/login/);
}
