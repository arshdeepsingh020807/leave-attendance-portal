import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { problem, server } from '@/test/server';
import { makeUser, renderApp } from '@/test/utils';
import type { AttendanceRow, Correction, TeamAttendance } from './api';

const page = <T,>(items: T[], totalItems = items.length) => ({ items, page: 0, size: 20, totalItems, totalPages: Math.max(1, Math.ceil(totalItems / 20)) });
const brief = { id: 14, name: 'Ravi Kumar', employeeCode: 'EMP-0014', department: 'Engineering' };

function correction(overrides: Partial<Correction> = {}): Correction {
  return {
    id: 31,
    employee: brief,
    workDate: '2026-11-19',
    checkIn: '09:38',
    checkOut: '18:45',
    reason: 'Forgot to check out after the release call.',
    status: 'PENDING',
    reviewRemarks: null,
    reviewedAt: null,
    createdAt: '2026-11-20T09:12:00+05:30',
    version: 3,
    ...overrides,
  };
}

function baseline() {
  server.use(
    http.get('/api/attendance/me/today', () =>
      HttpResponse.json({ workDate: '2026-11-27', dayKind: 'WORKING', holiday: null, leave: null, record: null, schedule: { startTime: '09:30', endTime: '18:30', graceMinutes: 15 }, canCheckIn: true, canCheckOut: false, serverTime: '2026-11-27T09:00:00+05:30' }),
    ),
    http.get('/api/lookups', () =>
      HttpResponse.json({ departments: [{ id: 3, name: 'Engineering', code: 'ENG' }, { id: 2, name: 'Finance', code: 'FIN' }], managers: [], leavePolicies: [], workSchedules: [] }),
    ),
    http.get('/api/employees', () => HttpResponse.json(page([]))),
  );
}

describe('attendance corrections', () => {
  it('[REQ-ATT-07] lists my requests and cancels a pending one after confirmation', async () => {
    baseline();
    const cancelled: string[] = [];
    let items = [correction({ employee: { ...brief, id: 11, name: 'Priya Sharma' } }), correction({ id: 24, status: 'REJECTED', reviewRemarks: 'Times do not match the badge log.' })];
    server.use(
      http.get('/api/attendance-corrections/mine', () => HttpResponse.json(page(items))),
      http.post('/api/attendance-corrections/:id/cancel', ({ params }) => {
        cancelled.push(String(params.id));
        items = items.map((item) => (item.id === 31 ? { ...item, status: 'CANCELLED' } : item));
        return HttpResponse.json(items[0]);
      }),
    );
    const user = userEvent.setup();
    renderApp('/attendance/corrections', makeUser());

    expect(await screen.findByText('Times do not match the badge log.')).toBeInTheDocument();
    expect(screen.queryByRole('tab', { name: 'Review queue' })).not.toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Cancel correction for 19 Nov 2026' }));
    const dialog = await screen.findByRole('alertdialog', { name: 'Cancel this correction?' });
    await user.click(within(dialog).getByRole('button', { name: 'Cancel request' }));
    await waitFor(() => expect(cancelled).toEqual(['31']));
    expect(await screen.findByText('Correction cancelled')).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByRole('button', { name: 'Cancel correction for 19 Nov 2026' })).not.toBeInTheDocument());
  });

  it('[REQ-UI-06] shows the empty state for an employee without requests', async () => {
    baseline();
    server.use(http.get('/api/attendance-corrections/mine', () => HttpResponse.json(page([]))));
    renderApp('/attendance/corrections', makeUser());
    expect(await screen.findByText('No correction requests')).toBeInTheDocument();
  });

  it('[REQ-ATT-07] [REQ-RBAC-04] HR rejects with required remarks and handles a stale version', async () => {
    baseline();
    const reviews: unknown[] = [];
    let reply: () => Response = () => problem(409, 'STALE_VERSION', 'This record was changed by someone else.');
    server.use(
      http.get('/api/attendance-corrections/mine', () => HttpResponse.json(page([]))),
      http.get('/api/attendance-corrections/queue', ({ request }) => {
        const status = new URL(request.url).searchParams.get('status');
        return HttpResponse.json(page(status === 'PENDING' ? [correction()] : []));
      }),
      http.post('/api/attendance-corrections/:id/reject', async ({ request }) => {
        reviews.push(await request.json());
        return reply();
      }),
    );
    const user = userEvent.setup();
    renderApp('/attendance/corrections?tab=review', makeUser('HR'));

    await user.click(await screen.findByRole('button', { name: 'Reject correction for Ravi Kumar' }));
    const dialog = await screen.findByRole('dialog', { name: 'Reject correction' });
    await user.click(within(dialog).getByRole('button', { name: 'Reject' }));
    expect(await within(dialog).findByText('Enter the reason for rejecting.')).toBeInTheDocument();
    expect(reviews).toHaveLength(0);

    await user.type(within(dialog).getByRole('textbox', { name: /Remarks/ }), 'Badge log shows 17:30.');
    await user.click(within(dialog).getByRole('button', { name: 'Reject' }));
    expect(await within(dialog).findByText(/changed or was already reviewed since you opened it/)).toBeInTheDocument();
    expect(reviews[0]).toEqual({ remarks: 'Badge log shows 17:30.', version: 3 });

    reply = () => HttpResponse.json(correction({ status: 'REJECTED' }));
    await user.click(within(dialog).getByRole('button', { name: 'Reject' }));
    expect(await screen.findByText('Correction rejected')).toBeInTheDocument();
  });

  it('[REQ-ATT-07] HR approves with optional remarks', async () => {
    baseline();
    const reviews: unknown[] = [];
    server.use(
      http.get('/api/attendance-corrections/queue', () => HttpResponse.json(page([correction()]))),
      http.post('/api/attendance-corrections/:id/approve', async ({ request }) => {
        reviews.push(await request.json());
        return HttpResponse.json(correction({ status: 'APPROVED' }));
      }),
    );
    const user = userEvent.setup();
    renderApp('/attendance/corrections?tab=review', makeUser('HR'));
    await user.click(await screen.findByRole('button', { name: 'Approve correction for Ravi Kumar' }));
    const dialog = await screen.findByRole('dialog', { name: 'Approve correction' });
    await user.click(within(dialog).getByRole('button', { name: 'Approve' }));
    expect(await screen.findByText('Correction approved')).toBeInTheDocument();
    expect(reviews).toEqual([{ remarks: null, version: 3 }]);
  });
});

const team: TeamAttendance = {
  date: '2026-11-27',
  members: [
    { employee: { id: 14, name: 'Ravi Kumar', employeeCode: 'EMP-0014', designation: 'Senior Software Engineer' }, status: 'IN_PROGRESS', checkIn: '2026-11-27T10:02:00+05:30', checkOut: null, workedMinutes: null, late: true, leave: null },
    { employee: { id: 15, name: 'Ananya Iyer', employeeCode: 'EMP-0015', designation: 'Product Designer' }, status: 'ON_LEAVE', checkIn: null, checkOut: null, workedMinutes: null, late: false, leave: { type: 'Earned Leave', session: 'FULL_DAY' } },
  ],
  summary: { present: 1, onLeave: 1, absent: 0, notCheckedIn: 3, late: 1 },
};

describe('team attendance', () => {
  it('[REQ-ATT-08] shows a manager the counts and members for a date, with each month in a drawer', async () => {
    baseline();
    const requests: string[] = [];
    const months: string[] = [];
    server.use(
      http.get('/api/attendance/team', ({ request }) => {
        requests.push(new URL(request.url).searchParams.toString());
        return HttpResponse.json(team);
      }),
      http.get('/api/attendance/employees/:id', ({ params }) => {
        months.push(String(params.id));
        return HttpResponse.json({ month: '2026-11', employee: { id: 14, name: 'Ravi Kumar' }, days: [], summary: { workingDays: 0, present: 0, halfDays: 0, shortDays: 0, workedHolidays: 0, absent: 0, leaveDays: 0, late: 0, earlyDepartures: 0, missingCheckouts: 0, workedMinutes: 0, averageMinutesPerDay: 0 } });
      }),
    );
    const user = userEvent.setup();
    renderApp('/attendance/team', makeUser('MANAGER'));

    expect(await screen.findByText('Ravi Kumar')).toBeInTheDocument();
    const notCheckedIn = screen.getByText('Not checked in', { selector: 'p' }).parentElement;
    expect(notCheckedIn).toHaveTextContent('3');
    expect(screen.getByRole('table', { name: 'Team members' })).toHaveTextContent('10:02');
    expect(screen.queryByRole('combobox', { name: 'Team' })).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Previous day' }));
    await waitFor(() => expect(requests).toContain('date=2026-11-26'));

    await user.click(screen.getAllByRole('button', { name: 'View month for Ravi Kumar' })[0] as HTMLElement);
    expect(await screen.findByRole('dialog', { name: 'Ravi Kumar' })).toBeInTheDocument();
    await waitFor(() => expect(months).toEqual(['14']));
  });

  it('[REQ-ATT-08] lets HR choose a department', async () => {
    baseline();
    const requests: string[] = [];
    server.use(
      http.get('/api/attendance/team', ({ request }) => {
        requests.push(new URL(request.url).searchParams.toString());
        return HttpResponse.json({ ...team, members: [] });
      }),
    );
    const user = userEvent.setup();
    renderApp('/attendance/team', makeUser('HR'));
    expect(await screen.findByText('No direct reports')).toBeInTheDocument();
    await user.click(screen.getByRole('combobox', { name: 'Team' }));
    await user.click(await screen.findByRole('option', { name: 'Finance' }));
    await waitFor(() => expect(requests).toContain('departmentId=2'));
    expect(await screen.findByText('No active employees')).toBeInTheDocument();
  });

  it('[REQ-RBAC-03] is not available to an employee without a team', async () => {
    renderApp('/attendance/team', makeUser());
    expect(await screen.findByRole('heading', { name: 'You do not have access to this page' })).toBeInTheDocument();
  });
});

function row(overrides: Partial<AttendanceRow> = {}): AttendanceRow {
  return {
    id: 100,
    employee: brief,
    workDate: '2026-11-26',
    checkIn: '2026-11-26T09:38:00+05:30',
    checkOut: null,
    workedMinutes: null,
    status: 'MISSING_CHECKOUT',
    late: false,
    earlyDeparture: false,
    source: 'SELF',
    version: 2,
    ...overrides,
  };
}

describe('attendance register', () => {
  it('[REQ-ATT-09] filters and sorts records on the server', async () => {
    baseline();
    const requests: URLSearchParams[] = [];
    server.use(
      http.get('/api/attendance', ({ request }) => {
        requests.push(new URL(request.url).searchParams);
        return HttpResponse.json(page([row()], 214));
      }),
    );
    const user = userEvent.setup();
    renderApp('/attendance/records', makeUser('HR'));
    expect(await screen.findByText('Showing 1–20 of 214')).toBeInTheDocument();
    expect(requests[0]?.get('sort')).toBe('workDate,desc');

    await user.click(screen.getByRole('combobox', { name: 'Status' }));
    await user.click(await screen.findByRole('option', { name: 'Missing check-out' }));
    await user.click(screen.getByRole('combobox', { name: 'Arrival' }));
    await user.click(await screen.findByRole('option', { name: 'Late only' }));
    await user.type(screen.getByLabelText('From date'), '2026-11-01');
    await waitFor(() => {
      const last = requests.at(-1);
      expect(last?.get('status')).toBe('MISSING_CHECKOUT');
      expect(last?.get('late')).toBe('true');
      expect(last?.get('from')).toBe('2026-11-01');
      expect(last?.get('page')).toBe('0');
    });
    await user.click(screen.getByRole('button', { name: 'Date' }));
    await waitFor(() => expect(requests.at(-1)?.get('sort')).toBe('workDate,asc'));
  });

  it('[REQ-ATT-09] [REQ-RBAC-04] blocks editing your own record and saves another with reason and version', async () => {
    baseline();
    const puts: unknown[] = [];
    let reply: () => Response = () => problem(409, 'STALE_VERSION', 'This record was changed by someone else.');
    server.use(
      http.get('/api/attendance', () =>
        HttpResponse.json(page([row(), row({ id: 99, employee: { id: 11, name: 'Priya Sharma', employeeCode: 'EMP-0011', department: 'People' }, status: 'PRESENT' })])),
      ),
      http.put('/api/attendance/:id', async ({ request }) => {
        puts.push(await request.json());
        return reply();
      }),
    );
    const user = userEvent.setup();
    renderApp('/attendance/records', makeUser('HR'));

    expect(await screen.findByRole('button', { name: 'Edit attendance of Priya Sharma on 26 Nov 2026' })).toBeDisabled();
    await user.click(screen.getByRole('button', { name: 'Edit attendance of Ravi Kumar on 26 Nov 2026' }));
    const dialog = await screen.findByRole('dialog', { name: 'Edit attendance' });
    expect(within(dialog).getByLabelText(/^Check-in time/)).toHaveValue('09:38');
    await user.click(within(dialog).getByRole('button', { name: 'Save changes' }));
    expect(await within(dialog).findByText('Enter the check-out time.')).toBeInTheDocument();
    expect(within(dialog).getByText('The reason must be 5 to 1000 characters.')).toBeInTheDocument();

    await user.type(within(dialog).getByLabelText(/^Check-out time/), '18:40');
    await user.type(within(dialog).getByLabelText(/^Reason/), 'Confirmed with badge log');
    await user.click(within(dialog).getByRole('button', { name: 'Save changes' }));
    expect(await within(dialog).findByText(/changed by someone else/)).toBeInTheDocument();
    expect(puts[0]).toEqual({ checkIn: '09:38', checkOut: '18:40', reason: 'Confirmed with badge log', version: 2 });

    reply = () => problem(403, 'SELF_APPROVAL', 'You cannot change your own attendance.');
    await user.click(within(dialog).getByRole('button', { name: 'Save changes' }));
    expect(await within(dialog).findByText('You cannot change your own attendance. Ask another HR colleague.')).toBeInTheDocument();

    reply = () => HttpResponse.json(row({ checkOut: '2026-11-26T18:40:00+05:30', status: 'PRESENT', version: 3 }));
    await user.click(within(dialog).getByRole('button', { name: 'Save changes' }));
    expect(await screen.findByText('Attendance updated')).toBeInTheDocument();
  });

  it('[REQ-ATT-09] adds a record for a chosen employee and shows server field errors', async () => {
    baseline();
    const posts: unknown[] = [];
    server.use(
      http.get('/api/attendance', () => HttpResponse.json(page([]))),
      http.get('/api/employees', () =>
        HttpResponse.json(page([{ id: 14, employeeCode: 'EMP-0014', name: 'Ravi Kumar', email: 'ravi@acme.test', designation: 'Engineer', department: { id: 3, name: 'Engineering' }, manager: null, status: 'ACTIVE', joiningDate: '2022-07-04' }])),
      ),
      http.post('/api/attendance', async ({ request }) => {
        posts.push(await request.json());
        return problem(400, 'VALIDATION_FAILED', 'The request contains invalid fields.', { errors: { workDate: 'The work date is before the joining date.' } });
      }),
    );
    const user = userEvent.setup();
    renderApp('/attendance/records', makeUser('HR'));
    expect(await screen.findByText('No attendance yet')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Add record' }));
    const dialog = await screen.findByRole('dialog', { name: 'Add attendance record' });
    await user.click(within(dialog).getByRole('button', { name: 'Add record' }));
    expect(await within(dialog).findByText('Choose an employee.')).toBeInTheDocument();
    expect(within(dialog).getByText('Enter the work date.')).toBeInTheDocument();

    await user.click(within(dialog).getByRole('combobox', { name: /Employee/ }));
    await user.click(await screen.findByRole('option', { name: /Ravi Kumar/ }));
    await user.type(within(dialog).getByLabelText(/^Work date/), '2020-01-06');
    await user.type(within(dialog).getByLabelText(/^Check-in time/), '09:30');
    await user.type(within(dialog).getByLabelText(/^Check-out time/), '18:30');
    await user.type(within(dialog).getByLabelText(/^Reason/), 'Missed check-in at the client site');
    await user.click(within(dialog).getByRole('button', { name: 'Add record' }));
    expect(await within(dialog).findByText('The work date is before the joining date.')).toBeInTheDocument();
    expect(posts[0]).toEqual({ employeeId: 14, workDate: '2020-01-06', checkIn: '09:30', checkOut: '18:30', reason: 'Missed check-in at the client site' });
  });

  it('[REQ-RBAC-05] is forbidden for managers', async () => {
    renderApp('/attendance/records', makeUser('MANAGER'));
    expect(await screen.findByRole('heading', { name: 'You do not have access to this page' })).toBeInTheDocument();
  });
});
