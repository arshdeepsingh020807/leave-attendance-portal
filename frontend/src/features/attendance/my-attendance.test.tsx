import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { delay, http, HttpResponse } from 'msw';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { problem, server } from '@/test/server';
import { makeUser, renderApp } from '@/test/utils';
import type { AttendanceDay, AttendanceMonth, TodayStatus } from './api';

const T = (date: string, time: string) => `${date}T${time}:00+05:30`;

function today(overrides: Partial<TodayStatus> = {}): TodayStatus {
  return {
    workDate: '2026-11-27',
    dayKind: 'WORKING',
    holiday: null,
    leave: null,
    record: null,
    schedule: { startTime: '09:30', endTime: '18:30', graceMinutes: 15 },
    canCheckIn: true,
    canCheckOut: false,
    serverTime: '2026-11-27T09:05:00+05:30',
    ...overrides,
  };
}

const open = { checkIn: T('2026-11-27', '09:41'), checkOut: null, workedMinutes: null, status: 'IN_PROGRESS' as const, late: false, earlyDeparture: false };

function day(date: string, status: AttendanceDay['status'], extra: Partial<AttendanceDay> = {}): AttendanceDay {
  return { date, kind: 'WORKING', status, checkIn: null, checkOut: null, workedMinutes: null, late: false, earlyDeparture: false, leave: null, holiday: null, ...extra };
}

function month(name = '2026-11'): AttendanceMonth {
  return {
    month: name,
    employee: { id: 11, name: 'Priya Sharma' },
    days: [
      day(`${name}-02`, 'PRESENT', { checkIn: T(`${name}-02`, '09:52'), checkOut: T(`${name}-02`, '18:41'), workedMinutes: 529, late: true }),
      day(`${name}-03`, 'ABSENT'),
      day(`${name}-19`, 'MISSING_CHECKOUT', { checkIn: T(`${name}-19`, '09:38') }),
      day(`${name}-21`, 'WEEKEND', { kind: 'WEEKEND' }),
      day(`${name}-24`, 'HOLIDAY', { kind: 'HOLIDAY', holiday: 'Guru Nanak Jayanti' }),
      day(`${name}-25`, 'HALF_DAY_LEAVE', { leave: { type: 'Sick Leave', session: 'FIRST_HALF' } }),
      day(`${name}-27`, 'NOT_CHECKED_IN'),
      day(`${name}-30`, 'UPCOMING'),
    ],
    summary: { workingDays: 20, present: 13, halfDays: 1, shortDays: 1, workedHolidays: 0, absent: 1, leaveDays: 2.5, late: 2, earlyDepartures: 1, missingCheckouts: 1, workedMinutes: 7410, averageMinutesPerDay: 494 },
  };
}

function serve(initial: TodayStatus = today()) {
  const months: (string | null)[] = [];
  let current = initial;
  server.use(
    http.get('/api/attendance/me/today', () => HttpResponse.json(current)),
    http.get('/api/attendance/me', ({ request }) => {
      const requested = new URL(request.url).searchParams.get('month');
      months.push(requested);
      return HttpResponse.json(month(requested ?? '2026-11'));
    }),
  );
  return { months, set: (next: TodayStatus) => (current = next) };
}

afterEach(() => vi.useRealTimers());

describe('my attendance', () => {
  it('[REQ-ATT-01] runs the working-session timer from the server clock, not the device clock', async () => {
    // The device clock is years off; only the offset to serverTime may be used.
    vi.useFakeTimers({ toFake: ['Date', 'setInterval', 'clearInterval'] });
    vi.setSystemTime(new Date('2031-05-01T00:00:00Z'));
    serve(today({ record: open, canCheckIn: false, canCheckOut: true, serverTime: '2026-11-27T14:12:30+05:30' }));
    renderApp('/attendance', makeUser());

    const timer = await screen.findByRole('timer');
    await waitFor(() => expect(timer).toHaveTextContent('04:31:30'));
    await act(async () => {
      await vi.advanceTimersByTimeAsync(5_000);
    });
    expect(timer).toHaveTextContent('04:31:35');
    expect(screen.getByText('09:41')).toBeInTheDocument();
  });

  it('[REQ-ATT-02] checks in once, even on a double click, and shows the open day', async () => {
    const state = serve();
    let posts = 0;
    server.use(
      http.post('/api/attendance/check-in', async () => {
        posts += 1;
        await delay(50);
        state.set(today({ record: open, canCheckIn: false, canCheckOut: true, serverTime: T('2026-11-27', '09:41') }));
        return HttpResponse.json({ id: 1, workDate: '2026-11-27', checkIn: open.checkIn, checkOut: null, status: 'IN_PROGRESS', late: false });
      }),
    );
    const user = userEvent.setup();
    renderApp('/attendance', makeUser());

    const button = await screen.findByRole('button', { name: 'Check in' });
    await user.dblClick(button);
    expect(await screen.findByText('Checked in at 09:41')).toBeInTheDocument();
    expect(await screen.findByRole('button', { name: 'Check out' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Check in' })).not.toBeInTheDocument();
    expect(posts).toBe(1);
  });

  it('[REQ-ATT-02] explains a duplicate check-in from another tab and refreshes the status', async () => {
    const state = serve();
    server.use(
      http.post('/api/attendance/check-in', () => {
        state.set(today({ record: open, canCheckIn: false, canCheckOut: true }));
        return problem(409, 'ALREADY_CHECKED_IN', 'You have already checked in today.');
      }),
    );
    const user = userEvent.setup();
    renderApp('/attendance', makeUser());
    await user.click(await screen.findByRole('button', { name: 'Check in' }));
    expect(await screen.findByText('You have already checked in today')).toBeInTheDocument();
    expect(screen.getByText('Your status has been refreshed.')).toBeInTheDocument();
    expect(await screen.findByRole('button', { name: 'Check out' })).toBeInTheDocument();
  });

  it('[REQ-ATT-03] does not warn about leaving early after the scheduled end', async () => {
    serve(today({ record: open, canCheckIn: false, canCheckOut: true, serverTime: '2026-11-27T18:45:00+05:30' }));
    const user = userEvent.setup();
    renderApp('/attendance', makeUser());
    await user.click(await screen.findByRole('button', { name: 'Check out' }));
    const dialog = await screen.findByRole('alertdialog', { name: 'Check out for today?' });
    expect(dialog).toHaveTextContent('You cannot check in again today.');
    expect(dialog).not.toHaveTextContent('early departure');
  });

  it('[REQ-ATT-02] asks for confirmation before checking out and shows the worked time', async () => {
    const state = serve(today({ record: open, canCheckIn: false, canCheckOut: true }));
    let posted = false;
    server.use(
      http.post('/api/attendance/check-out', () => {
        posted = true;
        state.set(today({ record: { ...open, checkOut: T('2026-11-27', '18:45'), workedMinutes: 544, status: 'PRESENT' }, canCheckIn: false }));
        return HttpResponse.json({ id: 1, checkOut: T('2026-11-27', '18:45'), workedMinutes: 544 });
      }),
    );
    const user = userEvent.setup();
    renderApp('/attendance', makeUser());
    await user.click(await screen.findByRole('button', { name: 'Check out' }));
    const dialog = await screen.findByRole('alertdialog', { name: 'Check out for today?' });
    expect(dialog).toHaveTextContent('It is before 18:30, so this is recorded as an early departure.');
    expect(posted).toBe(false);
    await user.click(within(dialog).getByRole('button', { name: 'Check out' }));
    expect(await screen.findByText('Checked out at 18:45')).toBeInTheDocument();
    expect(screen.getByText('You worked 9h 04m today.')).toBeInTheDocument();
    expect(await screen.findByText('Your day is complete. See you tomorrow.')).toBeInTheDocument();
  });

  it('[REQ-ATT-02] shows the server message when checking out was already done elsewhere', async () => {
    serve(today({ record: open, canCheckIn: false, canCheckOut: true }));
    server.use(http.post('/api/attendance/check-out', () => problem(409, 'ALREADY_CHECKED_OUT', 'You have already checked out today.')));
    const user = userEvent.setup();
    renderApp('/attendance', makeUser());
    await user.click(await screen.findByRole('button', { name: 'Check out' }));
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Check out' }));
    expect(await screen.findByText('You have already checked out today.')).toBeInTheDocument();
  });

  it('[REQ-ATT-11] blocks check-in on full-day leave and explains holiday work', async () => {
    serve(today({ leave: { type: 'Casual Leave', session: 'FULL_DAY' }, canCheckIn: false }));
    const { unmount } = renderApp('/attendance', makeUser());
    expect(await screen.findByText(/You are on approved Casual Leave today, so check-in is unavailable/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Check in' })).not.toBeInTheDocument();
    unmount();

    serve(today({ dayKind: 'HOLIDAY', holiday: { name: 'Diwali' } }));
    renderApp('/attendance', makeUser());
    expect(await screen.findByText(/Today is Diwali, a holiday\. Any time you work is recorded as worked-holiday time/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Check in' })).toBeInTheDocument();
  });

  it('[REQ-ATT-04] [REQ-ATT-05] [REQ-UI-08] lists every day status, the summary and navigates months', async () => {
    const { months } = serve();
    const user = userEvent.setup();
    renderApp('/attendance', makeUser());

    // The accessible name starts with the weekday, then repeats the visible words in order (WCAG 2.5.3).
    const monday = await screen.findByRole('button', { name: 'Mon 2, Late, Present, 09:52–18:41, 8h 49m' });
    expect(monday.textContent).toBe('2 Late Present 09:52–18:41 8h 49m');
    expect(screen.getByRole('button', { name: 'Thu 19, Missing check-out, 09:38–…' })).toBeInTheDocument();
    expect(screen.getByText('Days attended')).toBeInTheDocument();
    expect(screen.getByText('of 20 working days')).toBeInTheDocument();
    expect(screen.getByText('2.5')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'List' }));
    const table = screen.getByRole('table', { name: 'Attendance for November 2026' });
    for (const label of ['Present', 'Absent', 'Missing check-out', 'Weekend', 'Holiday', 'Half-day leave', 'Not checked in', 'Upcoming']) {
      expect(within(table).getByText(label)).toBeInTheDocument();
    }
    expect(within(table).getByText('Late')).toBeInTheDocument();
    expect(within(table).getByText('8h 49m')).toBeInTheDocument();

    expect(screen.getByRole('button', { name: 'Next month' })).toBeDisabled();
    await user.click(screen.getByRole('button', { name: 'Previous month' }));
    expect(await screen.findByRole('heading', { name: 'October 2026' })).toBeInTheDocument();
    expect(months).toEqual([null, '2026-10']);
    await user.click(screen.getByRole('button', { name: 'This month' }));
    expect(await screen.findByRole('heading', { name: 'November 2026' })).toBeInTheDocument();
  });

  it('[REQ-UI-06] shows an error with retry when the month cannot load', async () => {
    serve();
    let fail = true;
    server.use(http.get('/api/attendance/me', () => (fail ? problem(500, 'INTERNAL', 'Something went wrong on our side.') : HttpResponse.json(month()))));
    const user = userEvent.setup();
    renderApp('/attendance', makeUser());
    expect(await screen.findByText('Something went wrong on our side.', {}, { timeout: 3000 })).toBeInTheDocument();
    fail = false;
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByRole('heading', { name: 'November 2026' })).toBeInTheDocument();
  });

  it('[REQ-ATT-07] requests a correction for a missing check-out with the rules enforced', async () => {
    serve();
    const bodies: unknown[] = [];
    let reply: () => Response = () => problem(422, 'BUSINESS_RULE', 'Corrections can only be requested for the last 30 days.');
    server.use(
      http.post('/api/attendance-corrections', async ({ request }) => {
        bodies.push(await request.json());
        return reply();
      }),
    );
    const user = userEvent.setup();
    renderApp('/attendance', makeUser());

    await user.click(await screen.findByRole('button', { name: 'Thu 19, Missing check-out, 09:38–…' }));
    const details = await screen.findByRole('dialog', { name: 'Thursday, 19 November 2026' });
    expect(within(details).getByText(/left open without a check-out/)).toBeInTheDocument();
    await user.click(within(details).getByRole('button', { name: 'Request correction' }));

    const form = await screen.findByRole('dialog', { name: 'Request an attendance correction' });
    expect(within(form).getByLabelText(/^Date/)).toHaveValue('2026-11-19');
    expect(within(form).getByLabelText(/^Check-in time/)).toHaveValue('09:38');
    expect(within(form).getByLabelText(/^Check-out time/)).toHaveValue('18:30');

    await user.clear(within(form).getByLabelText(/^Check-out time/));
    await user.type(within(form).getByLabelText(/^Check-out time/), '09:00');
    await user.type(within(form).getByLabelText(/^Reason/), 'Bad');
    await user.click(within(form).getByRole('button', { name: 'Submit request' }));
    expect(await within(form).findByText('Check-out must be later than check-in.')).toBeInTheDocument();
    expect(within(form).getByText('The reason must be 5 to 1000 characters.')).toBeInTheDocument();
    expect(bodies).toHaveLength(0);

    await user.clear(within(form).getByLabelText(/^Check-out time/));
    await user.type(within(form).getByLabelText(/^Check-out time/), '18:45');
    await user.type(within(form).getByLabelText(/^Reason/), ' — forgot to check out after the release call');
    await user.click(within(form).getByRole('button', { name: 'Submit request' }));
    expect(await within(form).findByText('Corrections can only be requested for the last 30 days.')).toBeInTheDocument();
    expect(bodies[0]).toEqual({ workDate: '2026-11-19', checkIn: '09:38', checkOut: '18:45', reason: 'Bad — forgot to check out after the release call' });

    reply = () => HttpResponse.json({ id: 9 }, { status: 201 });
    await user.click(within(form).getByRole('button', { name: 'Submit request' }));
    expect(await screen.findByText('Correction requested')).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByRole('dialog', { name: 'Request an attendance correction' })).not.toBeInTheDocument());
  });

  it('[REQ-ATT-07] refuses a correction for today on the client', async () => {
    serve();
    const user = userEvent.setup();
    renderApp('/attendance', makeUser());
    await screen.findByRole('button', { name: 'Check in' });
    await user.click(screen.getByRole('button', { name: 'Request correction' }));
    const form = await screen.findByRole('dialog', { name: 'Request an attendance correction' });
    const date = within(form).getByLabelText(/^Date/);
    expect(date).toHaveAttribute('max', '2026-11-26');
    await user.type(date, '2026-11-27');
    await user.type(within(form).getByLabelText(/^Reason/), 'Testing today');
    await user.click(within(form).getByRole('button', { name: 'Submit request' }));
    expect(await within(form).findByText('Corrections are only for past days. Use check-in and check-out for today.')).toBeInTheDocument();
  });
});
