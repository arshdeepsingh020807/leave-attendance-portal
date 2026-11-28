import { http, HttpResponse } from 'msw';
import { setupServer } from 'msw/node';

export const CSRF_TOKEN = 'csrf-initial';

/** Simulates the server setting the readable XSRF-TOKEN cookie (fetch in Node does not apply Set-Cookie). */
export function setCsrfCookie(value: string) {
  document.cookie = `XSRF-TOKEN=${value}; path=/`;
}

export function problem(status: number, code: string, detail: string, extra: Record<string, unknown> = {}) {
  return HttpResponse.json(
    { type: 'about:blank', title: 'Error', status, detail, code, ...extra },
    { status, headers: { 'Content-Type': 'application/problem+json' } },
  );
}

/** Defaults every test starts from: a signed-out visitor of an organisation without email reset. */
export const server = setupServer(
  http.get('/api/auth/csrf', () => {
    setCsrfCookie(CSRF_TOKEN);
    return new HttpResponse(null, { status: 204 });
  }),
  http.get('/api/auth/config', () => HttpResponse.json({ organizationName: 'Acme Analytics', passwordResetByEmail: false })),
  http.get('/api/auth/me', () => problem(401, 'UNAUTHENTICATED', 'Sign in to continue.')),
  http.get('/api/notifications/unread-count', () => HttpResponse.json({ count: 0 })),
  http.get('/api/notifications', () => HttpResponse.json({ items: [], page: 0, size: 8, totalItems: 0, totalPages: 0 })),
);
