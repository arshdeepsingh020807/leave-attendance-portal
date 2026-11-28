import { http, HttpResponse } from 'msw';
import { describe, expect, it, vi } from 'vitest';
import { CSRF_TOKEN, problem, server, setCsrfCookie } from '@/test/server';
import { api, ApiError, download, NETWORK_ERROR, onSessionExpired, refreshCsrf } from './api';

describe('api client', () => {
  it('[REQ-AUTH-08] sends the CSRF cookie value as X-XSRF-TOKEN on state-changing requests only', async () => {
    setCsrfCookie('token-1');
    const seen: Record<string, string | null> = {};
    server.use(
      http.get('/api/things', ({ request }) => {
        seen.get = request.headers.get('X-XSRF-TOKEN');
        return HttpResponse.json([]);
      }),
      http.post('/api/things', ({ request }) => {
        seen.post = request.headers.get('X-XSRF-TOKEN');
        return HttpResponse.json({ id: 1 });
      }),
      http.delete('/api/things/1', ({ request }) => {
        seen.del = request.headers.get('X-XSRF-TOKEN');
        return new HttpResponse(null, { status: 204 });
      }),
    );

    await api.get('/api/things');
    await expect(api.post('/api/things', { name: 'x' })).resolves.toEqual({ id: 1 });
    await expect(api.del('/api/things/1')).resolves.toBeUndefined();
    expect(seen).toEqual({ get: null, post: 'token-1', del: 'token-1' });
  });

  it('[REQ-AUTH-08] refreshes the token and retries exactly once after CSRF_REJECTED', async () => {
    setCsrfCookie('stale');
    const tokens: (string | null)[] = [];
    server.use(
      http.get('/api/auth/csrf', () => {
        setCsrfCookie('fresh');
        return new HttpResponse(null, { status: 204 });
      }),
      http.post('/api/things', ({ request }) => {
        const token = request.headers.get('X-XSRF-TOKEN');
        tokens.push(token);
        return token === 'fresh'
          ? HttpResponse.json({ ok: true })
          : problem(403, 'CSRF_REJECTED', 'The security token is missing or invalid.');
      }),
    );

    await expect(api.post('/api/things')).resolves.toEqual({ ok: true });
    expect(tokens).toEqual(['stale', 'fresh']);
  });

  it('[REQ-AUTH-08] gives up after one retry when the token is still rejected', async () => {
    let attempts = 0;
    server.use(
      http.post('/api/things', () => {
        attempts += 1;
        return problem(403, 'CSRF_REJECTED', 'The security token is missing or invalid.');
      }),
    );
    await expect(api.post('/api/things')).rejects.toMatchObject({ status: 403, code: 'CSRF_REJECTED' });
    expect(attempts).toBe(2);
  });

  it('does not retry a plain 403 FORBIDDEN', async () => {
    let attempts = 0;
    server.use(
      http.post('/api/things', () => {
        attempts += 1;
        return problem(403, 'FORBIDDEN', 'You do not have permission to perform this action.');
      }),
    );
    await expect(api.post('/api/things')).rejects.toMatchObject({ code: 'FORBIDDEN' });
    expect(attempts).toBe(1);
  });

  it('parses RFC 9457 problems into ApiError with field errors and retry time', async () => {
    server.use(
      http.put('/api/things/1', () =>
        problem(400, 'VALIDATION_FAILED', 'The request contains invalid fields.', {
          errors: { phone: 'Enter a valid phone number.', ignored: 3 },
        }),
      ),
      http.post('/api/auth/login', () =>
        problem(429, 'RATE_LIMITED', 'Too many attempts. Try again later.', { retryAfterSeconds: 90 }),
      ),
    );

    const validation = await api.put('/api/things/1', {}).catch((error: unknown) => error);
    expect(validation).toBeInstanceOf(ApiError);
    expect(validation).toMatchObject({
      status: 400,
      code: 'VALIDATION_FAILED',
      message: 'The request contains invalid fields.',
      fieldErrors: { phone: 'Enter a valid phone number.' },
    });
    await expect(api.post('/api/auth/login', {})).rejects.toMatchObject({ code: 'RATE_LIMITED', retryAfterSeconds: 90 });
  });

  it('falls back to a status message when the error body is not JSON', async () => {
    server.use(http.get('/api/things', () => new HttpResponse('<html>Bad gateway</html>', { status: 502 })));
    await expect(api.get('/api/things')).rejects.toMatchObject({ status: 502, code: 'HTTP_502' });
  });

  it('reports network failures as a typed error', async () => {
    server.use(http.get('/api/things', () => HttpResponse.error()));
    await expect(api.get('/api/things')).rejects.toMatchObject({ status: 0, code: NETWORK_ERROR });
  });

  it('builds query strings and skips empty values', async () => {
    let url = '';
    server.use(
      http.get('/api/things', ({ request }) => {
        url = new URL(request.url).search;
        return HttpResponse.json([]);
      }),
    );
    await api.get('/api/things', { page: 0, q: '', status: ['APPROVED', 'PENDING'], from: undefined, mine: true });
    expect(url).toBe('?page=0&status=APPROVED&status=PENDING&mine=true');
  });

  it('[REQ-UI-10] emits a session-expired event on 401 SESSION_EXPIRED and UNAUTHENTICATED', async () => {
    const listener = vi.fn();
    const stop = onSessionExpired(listener);
    server.use(
      http.get('/api/a', () => problem(401, 'SESSION_EXPIRED', 'Your session has expired. Sign in again.')),
      http.get('/api/b', () => problem(401, 'UNAUTHENTICATED', 'Sign in to continue.')),
    );
    await expect(api.get('/api/a')).rejects.toBeInstanceOf(ApiError);
    await expect(api.get('/api/b')).rejects.toBeInstanceOf(ApiError);
    stop();
    expect(listener).toHaveBeenCalledTimes(2);
  });

  it('[REQ-UI-10] does not emit the event for the sign-in and bootstrap calls', async () => {
    const listener = vi.fn();
    const stop = onSessionExpired(listener);
    server.use(http.post('/api/auth/login', () => problem(401, 'INVALID_CREDENTIALS', 'The email or password is incorrect.')));
    await expect(api.post('/api/auth/login', {})).rejects.toMatchObject({ code: 'INVALID_CREDENTIALS' });
    await expect(api.get('/api/auth/me')).rejects.toMatchObject({ status: 401 });
    stop();
    expect(listener).not.toHaveBeenCalled();
  });

  it('refreshCsrf stores the new cookie', async () => {
    await refreshCsrf();
    expect(document.cookie).toContain(`XSRF-TOKEN=${CSRF_TOKEN}`);
  });

  it('[REQ-RPT-10] downloads a file using the name from Content-Disposition', async () => {
    server.use(
      http.get('/api/reports/leave.csv', () =>
        HttpResponse.text('a,b\n1,2', {
          headers: { 'Content-Type': 'text/csv', 'Content-Disposition': `attachment; filename*=UTF-8''leave%20report.csv` },
        }),
      ),
    );
    const createObjectURL = vi.fn(() => 'blob:report');
    const revokeObjectURL = vi.fn();
    Object.assign(URL, { createObjectURL, revokeObjectURL });
    const names: string[] = [];
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (this: HTMLAnchorElement) {
      names.push(this.download);
    });

    await download('/api/reports/leave.csv', { month: '2026-11' }, 'export.csv');

    expect(click).toHaveBeenCalledOnce();
    expect(names).toEqual(['leave report.csv']);
    expect(revokeObjectURL).toHaveBeenCalledWith('blob:report');
  });
});
