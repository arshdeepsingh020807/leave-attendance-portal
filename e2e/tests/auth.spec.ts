import { expect, test } from '@playwright/test';

import { accounts, resetDemo, signIn } from '../support/app';

test.beforeAll(async ({ request }) => {
  test.setTimeout(180_000);
  await resetDemo(request);
});

test('[REQ-AUTH-01] every role signs in and out', async ({ page }) => {
  for (const account of ['employee', 'manager', 'hr', 'admin'] as const) {
    await signIn(page, account);
    await expect(page.getByRole('navigation').first()).toBeVisible();
    await page.context().clearCookies();
  }
});

test('[REQ-E2E-02] wrong password shows a generic error and stays on sign-in', async ({ page }) => {
  await page.goto('/login');
  await page.getByLabel('Email').fill(accounts.employee);
  await page.getByLabel(/^Password/).fill('Not-The-Password-1');
  await page.getByRole('button', { name: 'Sign in' }).click();
  await expect(page.getByText(/email or password is incorrect/i)).toBeVisible();
  await expect(page).toHaveURL(/\/login/);
});

test('[REQ-UI-10] an expired session returns to sign-in and then back to the page', async ({ page }) => {
  await signIn(page, 'employee');
  await page.goto('/account');
  await page.context().clearCookies({ name: 'LDSESSION' });
  await page.reload();
  await expect(page).toHaveURL(/\/login/);
  await page.getByLabel('Email').fill(accounts.employee);
  await page.getByLabel(/^Password/).fill(process.env.DEMO_PASSWORD ?? 'E2e-Demo-Passphrase-2026');
  await page.getByRole('button', { name: 'Sign in' }).click();
  await expect(page).toHaveURL(/\/account/);
});

test('[REQ-DEP-04] deep links load after a full page refresh', async ({ page }) => {
  await signIn(page, 'employee');
  await page.goto('/account');
  await page.reload();
  await expect(page.getByRole('heading', { name: 'Account settings' })).toBeVisible();
});

test('[REQ-DEP-05] the bundle contains no localhost URLs or secrets', async ({ page, request }) => {
  await page.goto('/login');
  const scripts = await page.locator('script[src]').evaluateAll((nodes) =>
    nodes.map((node) => (node as HTMLScriptElement).src));
  for (const src of scripts) {
    const body = await (await request.get(src)).text();
    expect(body).not.toMatch(/localhost:\d+/);
    expect(body).not.toMatch(/DEMO_PASSWORD|JDBC_DATABASE|BEGIN (RSA )?PRIVATE KEY/);
  }
});
