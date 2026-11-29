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
  // The home page: a new joiner's personal dashboard with nothing recorded yet.
  http.get('/api/dashboard/employee', () =>
    HttpResponse.json({
      today: {
        workDate: '2026-11-27',
        dayKind: 'WORKING',
        holiday: null,
        leave: null,
        record: null,
        schedule: { startTime: '09:30', endTime: '18:30', graceMinutes: 15 },
        canCheckIn: true,
        canCheckOut: false,
        serverTime: '2026-11-27T09:05:00+05:30',
      },
      month: { month: '2026-11', summary: { workingDays: 0, present: 0, halfDays: 0, shortDays: 0, workedHolidays: 0, absent: 0, leaveDays: 0, late: 0, earlyDepartures: 0, missingCheckouts: 0, workedMinutes: 0, averageMinutesPerDay: 0 } },
      trend: [],
      balances: [],
      recentRequests: [],
      upcomingHolidays: [],
      notifications: [],
      unreadNotifications: 0,
      pending: { leaveRequests: 0, corrections: 0 },
    }),
  ),
);
