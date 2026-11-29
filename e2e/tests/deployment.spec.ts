import { expect, test } from '@playwright/test';

import { baseURL, demoPassword } from '../playwright.config';

/**
 * Read-only checks of a running deployment: they change no data, so the same spec runs against the local jar, the
 * Docker image in CI and the live site (E2E_BASE_URL=https://… npx playwright test deployment).
 */
const secure = baseURL.startsWith('https://');

test('[REQ-DEP-03] liveness and readiness probes report UP', async ({ request }) => {
  for (const probe of ['liveness', 'readiness']) {
    const response = await request.get(`/actuator/health/${probe}`);
    expect(response.status()).toBe(200);
    expect(await response.json()).toEqual({ status: 'UP' });
  }
});

test('[REQ-DEP-01] the image serves the app shell and its fingerprinted assets', async ({ page, request }) => {
  const shell = await request.get('/');
  expect(shell.status()).toBe(200);
  expect(shell.headers()['content-type']).toContain('text/html');
  const html = await shell.text();
  expect(html).toContain('<div id="root">');

  const asset = html.match(/\/assets\/[^"]+\.js/)?.[0];
  expect(asset, 'index.html references a fingerprinted script').toBeTruthy();
  const script = await request.get(asset as string);
  expect(script.status()).toBe(200);
  expect(script.headers()['cache-control']).toBe('max-age=31536000, public, immutable');

  await page.goto('/login');
  await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible();
});

test('[REQ-DEP-04] client routes return the app; unknown API routes return JSON', async ({ request }) => {
  const deepLink = await request.get('/leave/requests/1');
  expect(deepLink.status()).toBe(200);
  expect(await deepLink.text()).toContain('<div id="root">');

  const api = await request.get('/api/does-not-exist');
  expect(api.status()).toBe(401);
  expect(api.headers()['content-type']).toContain('application/problem+json');
});

test('[REQ-AUTH-12] responses carry the security headers', async ({ request }) => {
  for (const path of ['/', '/api/auth/config']) {
    const headers = (await request.get(path)).headers();
    expect(headers['content-security-policy']).toContain("frame-ancestors 'none'");
    expect(headers['content-security-policy']).toContain("script-src 'self'");
    expect(headers['x-content-type-options']).toBe('nosniff');
    expect(headers['x-frame-options']).toBe('DENY');
    expect(headers['referrer-policy']).toBe('strict-origin-when-cross-origin');
  }
});

test('[REQ-AUTH-09] other origins get no CORS permission', async ({ request }) => {
  const preflight = await request.fetch('/api/auth/login', {
    method: 'OPTIONS',
    headers: { Origin: 'https://attacker.example', 'Access-Control-Request-Method': 'POST' },
  });
  expect(preflight.headers()['access-control-allow-origin']).toBeUndefined();
});

test('[REQ-AUTH-07] [REQ-AUTH-08] sign-in needs the CSRF token and sets a hardened session cookie', async ({ request }) => {
  const credentials = { email: 'employee@meridian.example', password: demoPassword };
  const withoutToken = await request.post('/api/auth/login', { data: credentials });
  expect(withoutToken.status()).toBe(403);

  await request.get('/api/auth/csrf');
  const token = (await request.storageState()).cookies.find((cookie) => cookie.name === 'XSRF-TOKEN')?.value ?? '';
  const signIn = await request.post('/api/auth/login', { data: credentials, headers: { 'X-XSRF-TOKEN': token } });
  expect(signIn.status()).toBe(200);
  const sessionCookie = signIn.headersArray().find((h) => h.name.toLowerCase() === 'set-cookie' && h.value.startsWith('LDSESSION='));
  expect(sessionCookie?.value).toMatch(/HttpOnly/i);
  expect(sessionCookie?.value).toMatch(/SameSite=Lax/i);
  if (secure) expect(sessionCookie?.value).toMatch(/Secure/i);
});
