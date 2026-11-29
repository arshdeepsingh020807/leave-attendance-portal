import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { delay, http, HttpResponse } from 'msw';
import { afterEach, describe, expect, it, vi } from 'vitest';
import type { Role } from '@/auth/types';
import { problem, server } from '@/test/server';
import { makeUser, renderApp } from '@/test/utils';
import type { EmployeeDashboard } from './api';
import { adminDashboard, employeeDashboard, hrDashboard, managerDashboard } from './fixtures';

const payloads = { employee: employeeDashboard, manager: managerDashboard, hr: hrDashboard, admin: adminDashboard };

/** Serves every dashboard and records which ones were requested. */
function serveDashboards(overrides: Partial<Record<keyof typeof payloads, unknown>> = {}) {
  const requested: string[] = [];
  server.use(
    http.get('/api/dashboard/:view', ({ params }) => {
      const view = String(params.view) as keyof typeof payloads;
      requested.push(view);
      return HttpResponse.json(overrides[view] ?? payloads[view]);
    }),
  );
  return requested;
}

afterEach(() => vi.useRealTimers());

/** The card whose heading matches; cards are plain sections. */
function card(name: string | RegExp): HTMLElement {
  const section = screen.getByRole('heading', { name }).closest('section');
  if (!section) throw new Error(`No card titled ${String(name)}`);
  return section;
}

describe('dashboard views', () => {
  it.each<[Role, string[], string, string]>([
    ['EMPLOYEE', [], 'My day', 'employee'],
    ['MANAGER', ['My day', 'Team'], 'Team', 'manager'],
    ['HR', ['My day', 'Organisation'], 'Organisation', 'hr'],
    ['ADMIN', ['My day', 'Administration'], 'Administration', 'admin'],
  ])('[REQ-DASH-01] [REQ-DASH-02] [REQ-DASH-03] [REQ-DASH-04] %s sees the right views and fetches only the visible one', async (role, tabs, selected, endpoint) => {
    const requested = serveDashboards();
    renderApp('/', makeUser(role));
    await screen.findByRole('heading', { level: 1 });
    if (tabs.length === 0) {
      expect(screen.queryByRole('tablist')).not.toBeInTheDocument();
      expect(await screen.findByText('Today')).toBeInTheDocument();
    } else {
      const list = screen.getByRole('tablist', { name: 'Dashboard view' });
      expect(within(list).getAllByRole('tab').map((tab) => tab.textContent)).toEqual(tabs);
      expect(screen.getByRole('tab', { name: selected })).toHaveAttribute('aria-selected', 'true');
    }
    await waitFor(() => expect(requested).toEqual([endpoint]));
  });

  it('[REQ-DASH-02] keeps the selected view in the URL and restores it from a link', async () => {
    const requested = serveDashboards();
    const user = userEvent.setup();
    const { router } = renderApp('/?view=me', makeUser('MANAGER'));
    expect(await screen.findByRole('tab', { name: 'My day' })).toHaveAttribute('aria-selected', 'true');
    expect(await screen.findByText('You are checked in')).toBeInTheDocument();

    await user.click(screen.getByRole('tab', { name: 'Team' }));
    expect(router.state.location.search).toBe('?view=team');
    expect(await screen.findByText('Team today')).toBeInTheDocument();
    expect(requested).toEqual(['employee', 'manager']);
  });

  it('[REQ-DASH-04] ignores a view the user may not open', async () => {
    const requested = serveDashboards();
    renderApp('/?view=admin', makeUser('EMPLOYEE'));
    expect(await screen.findByText('You are checked in')).toBeInTheDocument();
    expect(requested).toEqual(['employee']);
  });
});

describe('My day', () => {
  it('[REQ-DASH-01] shows balances, attendance, requests, approval progress, holidays and notifications from the server', async () => {
    serveDashboards();
    renderApp('/', makeUser());
    expect(await screen.findByRole('heading', { level: 1, name: 'Good afternoon, Priya' })).toBeInTheDocument();
    // The greeting can render from the device clock before the data arrives; wait for the data itself.
    await screen.findByRole('heading', { name: 'Leave balance' });

    await screen.findByRole('heading', { name: 'Leave balance' });
    const balance = card('Leave balance');
    expect(balance).toHaveTextContent('Casual leave5.5 of 11 left');
    expect(balance).toHaveTextContent('1 day awaiting approval');
    expect(balance).toHaveTextContent('Unpaid leave2 used this year');

    const attendance = card('Attendance');
    expect(attendance).toHaveTextContent('November 2026');
    expect(within(attendance).getByText('Present').nextSibling).toHaveTextContent('16');
    expect(within(attendance).getByText('Leave days').nextSibling).toHaveTextContent('2.5');
    expect(within(attendance).getByText('Average day').nextSibling).toHaveTextContent('8h 14m');

    const requests = card('Recent leave requests');
    expect(requests).toHaveTextContent('1 awaiting approval · 2 corrections pending');
    expect(within(requests).getByRole('link', { name: /Casual leave.*Awaiting HR/ })).toHaveAttribute('href', '/leave/requests/214');
    expect(within(requests).getByRole('link', { name: /Sick leave.*28 Aug · 0.5 days · Second half.*Rejected by manager/ })).toBeInTheDocument();

    const progress = card('Approval progress');
    expect(within(progress).getByText(/Manager review/)).toHaveTextContent('(complete)');
    expect(within(progress).getByText(/HR review/)).toHaveTextContent('(current step)');

    expect(screen.getByText('Christmas Day')).toBeInTheDocument();
    expect(screen.getByText('4 unread')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /Casual leave approved by your manager/ })).toHaveAttribute('href', '/leave/requests/214');
    expect(within(screen.getByRole('main')).getByRole('link', { name: 'Apply for leave' })).toHaveAttribute('href', '/leave/apply');
    expect(screen.getByRole('link', { name: 'Request correction' })).toHaveAttribute('href', '/attendance/corrections');
  });

  it('[REQ-DASH-01] [REQ-ATT-01] runs the working timer from the server check-in time, not the device clock', async () => {
    // The device clock is three hours behind the server; the timer must still count from the server's times.
    vi.useFakeTimers({ toFake: ['Date', 'setInterval', 'clearInterval'] });
    vi.setSystemTime(new Date('2026-11-27T05:00:00Z'));
    serveDashboards();
    renderApp('/', makeUser());
    expect(await screen.findByText('03:40:53')).toBeInTheDocument();
    expect(screen.getByText('Late arrival')).toBeInTheDocument();
    expect(screen.getByRole('progressbar', { name: 'Time worked against the scheduled day' })).toHaveAttribute('aria-valuetext', '3h 40m of 9h');

    act(() => {
      vi.advanceTimersByTime(2000);
    });
    expect(screen.getByText('03:40:55')).toBeInTheDocument();
  });

  it('[REQ-DASH-01] [REQ-ATT-01] checks in and shows the new state from the server', async () => {
    let checkedIn = false;
    const notCheckedIn: EmployeeDashboard = {
      ...employeeDashboard,
      today: { ...employeeDashboard.today, record: null, canCheckIn: true, canCheckOut: false },
    };
    server.use(
      http.get('/api/dashboard/employee', () => HttpResponse.json(checkedIn ? employeeDashboard : notCheckedIn)),
      http.post('/api/attendance/check-in', () => {
        checkedIn = true;
        return HttpResponse.json({ id: 1 });
      }),
    );
    const user = userEvent.setup();
    renderApp('/', makeUser());
    expect(await screen.findByText('You have not checked in yet')).toBeInTheDocument();
    expect(screen.getByText(/Shift 9:30 am – 6:30 pm · 15 min/)).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Check in' }));
    expect(await screen.findByText('You are checked in')).toBeInTheDocument();
    expect(screen.getByText('Checked in')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Check out' })).toBeInTheDocument();
    expect(checkedIn).toBe(true);
  });

  it('[REQ-ATT-02] explains a refused check-out', async () => {
    serveDashboards();
    server.use(http.post('/api/attendance/check-out', () => problem(409, 'ALREADY_CHECKED_OUT', 'You have already checked out today.')));
    const user = userEvent.setup();
    renderApp('/', makeUser());
    await user.click(await screen.findByRole('button', { name: 'Check out' }));
    expect(await screen.findByText('Could not check out')).toBeInTheDocument();
    expect(screen.getByText('You have already checked out today.')).toBeInTheDocument();
  });

  it('[REQ-DASH-01] shows the attendance trend as an accessible chart with a table view', async () => {
    serveDashboards();
    const user = userEvent.setup();
    renderApp('/', makeUser());
    const chart = await screen.findByRole('img', { name: /Attendance over the last 2 months: 35 days attended and 7 late arrivals/ });
    expect(chart).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'View as table' }));
    const table = screen.getByRole('table', { name: 'Attendance by month' });
    expect(within(table).getAllByRole('row').map((row) => row.textContent)).toEqual([
      'MonthDays attendedLate arrivalsAverage day',
      'October 20261948h 1m',
      'November 20261638h 14m',
    ]);
    expect(screen.getByRole('button', { name: 'View as chart' })).toHaveAttribute('aria-pressed', 'true');
  });

  it('[REQ-DASH-01] explains what will appear for a new joiner', async () => {
    renderApp('/', makeUser());
    expect(await screen.findByText('No leave requests yet')).toBeInTheDocument();
    expect(screen.getByText('No balances yet')).toBeInTheDocument();
    expect(screen.getByText('No upcoming holidays')).toBeInTheDocument();
    expect(screen.getByText('No notifications yet')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Check in' })).toBeInTheDocument();
  });
});

describe('Team, Organisation and Administration', () => {
  it('[REQ-DASH-02] shows the team status, approvals, overlaps, absences and trend', async () => {
    serveDashboards();
    renderApp('/?view=team', makeUser('MANAGER'));
    expect(await screen.findByRole('img', { name: 'Team status today: Present 6, On leave 2, Absent 0, Not checked in 1' })).toBeInTheDocument();
    expect(screen.getByText('9 direct reports')).toBeInTheDocument();
    expect(screen.getByText(/of those present arrived late today/)).toHaveTextContent('1 of those present arrived late today.');

    const waiting = card(/Waiting for you/);
    expect(waiting).toHaveTextContent('Oldest 1 of 7 requests');
    expect(within(waiting).getByRole('link', { name: /Meera Pillai.*21–31 Dec · 8 days/ })).toHaveAttribute('href', '/leave/requests/211');
    expect(within(waiting).getByRole('link', { name: 'Review all' })).toHaveAttribute('href', '/approvals');

    const overlap = screen.getByRole('region', { name: 'Overlapping leave in the next 30 days' });
    expect(overlap).toHaveTextContent('23–24 DecUp to 3 awayMeera Pillai (pending), Vikram Singh');

    const awayCard = card("Who's away");
    expect(awayCard).toHaveTextContent('TodayKarthik RaghavanEarned leave · 25–28 Nov');
    expect(awayCard).toHaveTextContent('Also this weekArjun Nair');

    expect(screen.getByRole('img', { name: /averaged 93%, latest 86% on 27 Nov/ })).toBeInTheDocument();
    expect(card('Your recent decisions')).toHaveTextContent("Rejected Rahul Deshpande's casual leave“Release week.”");
  });

  it('[REQ-DASH-03] shows organisation figures, departments by share present and the workforce trend', async () => {
    serveDashboards();
    const user = userEvent.setup();
    renderApp('/', makeUser('HR'));
    const kpis = await screen.findByRole('list', { name: 'Organisation today' });
    expect(within(kpis).getAllByRole('listitem').map((item) => item.textContent)).toEqual([
      'Active employees148',
      'Present today12188% of those expected',
      'On leave today11',
      'Awaiting HR approval6',
      'Correction requests4',
    ]);
    expect(within(kpis).getByRole('link', { name: /Correction requests/ })).toHaveAttribute('href', '/attendance/corrections');

    const departments = screen.getAllByRole('img', { name: /^(Finance|Sales):/ }).map((bar) => bar.getAttribute('aria-label'));
    expect(departments).toEqual([
      'Finance: Present 11, On leave 1, Absent 0, Not checked in 0',
      'Sales: Present 17, On leave 2, Absent 1, Not checked in 4',
    ]);
    expect(screen.getByRole('list', { name: 'Approved leave days by type' })).toHaveTextContent(/^Earned leave934.5 daysCasual leave612.5 daysUnpaid leave1 day$/);
    expect(card('Leave requests this month')).toHaveTextContent('Awaiting HR6Approved83');
    expect(card('Attendance exceptions')).toHaveTextContent('Open missing check-outsAll past days still without a check-out8');

    expect(screen.getByRole('img', { name: 'Headcount went from 147 in October 2026 to 148 in November 2026.' })).toBeInTheDocument();
    await user.click(screen.getAllByRole('button', { name: 'View as table' })[1] as HTMLElement);
    expect(screen.getByRole('table', { name: 'Workforce by month' })).toHaveTextContent('November 2026148' + '32');
    expect(screen.getByRole('link', { name: 'Monthly attendance' })).toHaveAttribute('href', '/reports?type=monthly-attendance');
  });

  it('[REQ-DASH-04] shows accounts, roles, departments without a head and recent activity', async () => {
    serveDashboards();
    renderApp('/', makeUser('ADMIN'));
    const kpis = await screen.findByRole('list', { name: 'Accounts and sign-ins' });
    expect(kpis).toHaveTextContent('Failed sign-ins, last 7 days173% of attempts');
    expect(within(kpis).getByRole('link', { name: /Employees without a manager3/ })).toHaveAttribute('href', '/employees');
    expect(screen.getByRole('list', { name: 'Active users by role' })).toHaveTextContent('Administrator2Employee151');
    const departments = screen.getByRole('table', { name: 'Active departments with head count and head' });
    expect(within(departments).getAllByRole('row')[1]).toHaveTextContent('IT ServicesIT16No head');
    expect(screen.getByText('2 active · 1 without a head')).toBeInTheDocument();
    expect(screen.getByText('Roles changed')).toBeInTheDocument();
    expect(within(screen.getByRole('main')).getByRole('link', { name: 'Audit log' })).toHaveAttribute('href', '/admin/audit');
  });

  it('[REQ-DASH-02] explains an empty team', async () => {
    serveDashboards({
      manager: { ...managerDashboard, teamSize: 0, today: { present: 0, onLeave: 0, absent: 0, notCheckedIn: 0, late: 0 }, onLeaveToday: [], onLeaveThisWeek: [], pendingApprovals: { count: 0, items: [] }, overlaps: [], trend: [], recentActivity: [] },
    });
    renderApp('/?view=team', makeUser('MANAGER'));
    expect(await screen.findByText('No direct reports yet')).toBeInTheDocument();
    expect(screen.getByText('You are all caught up')).toBeInTheDocument();
    expect(screen.getByText('Everyone is in this week')).toBeInTheDocument();
    expect(screen.queryByRole('region', { name: /Overlapping leave/ })).not.toBeInTheDocument();
  });

  it.each<[Role, string, string]>([
    ['EMPLOYEE', 'employee', 'Your dashboard could not be loaded'],
    ['MANAGER', 'manager', 'The team dashboard could not be loaded'],
    ['HR', 'hr', 'The organisation dashboard could not be loaded'],
    ['ADMIN', 'admin', 'The administration dashboard could not be loaded'],
  ])('[REQ-UI-06] %s view shows loading, then an error with a working retry', async (role, endpoint, title) => {
    let fail = true;
    server.use(
      http.get(`/api/dashboard/${endpoint}`, async () => {
        await delay(30);
        return fail ? problem(403, 'FORBIDDEN', 'You do not have permission to perform this action.') : HttpResponse.json(payloads[endpoint as keyof typeof payloads]);
      }),
    );
    const user = userEvent.setup();
    renderApp('/', makeUser(role));
    expect(await screen.findByText('Loading dashboard…')).toBeInTheDocument();
    expect(await screen.findByText(title)).toBeInTheDocument();
    fail = false;
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    await waitFor(() => expect(screen.queryByText(title)).not.toBeInTheDocument());
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });
});
