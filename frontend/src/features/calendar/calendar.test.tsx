import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it, vi } from 'vitest';
import { problem, server } from '@/test/server';
import { makeUser, renderApp } from '@/test/utils';
import { serveLeaveBasics } from '@/features/leave/fixtures';
import type { CalendarDay, CalendarLeave } from './api';
import { MOBILE_QUERY } from './api';

const leave = (requestId: number, name: string, status: CalendarLeave['status'] = 'APPROVED'): CalendarLeave => ({
  requestId,
  employee: { id: requestId, name },
  leaveType: { code: 'CL', name: 'Casual leave', color: '#2563eb' },
  status,
  session: 'FULL_DAY',
});

/** December 2026 starts on a Tuesday; the 9th is Diwali in this fixture. */
function month(value: string): { month: string; days: CalendarDay[] } {
  const [year, monthNumber] = value.split('-').map(Number) as [number, number];
  const last = new Date(year, monthNumber, 0).getDate();
  return {
    month: value,
    days: Array.from({ length: last }, (_, index) => {
      const date = `${value}-${String(index + 1).padStart(2, '0')}`;
      const weekday = new Date(year, monthNumber - 1, index + 1).getDay();
      const holiday = date === '2026-12-09' ? { name: 'Diwali', type: 'PUBLIC' as const } : null;
      return {
        date,
        kind: holiday ? 'HOLIDAY' : weekday === 0 || weekday === 6 ? 'WEEKEND' : 'WORKING',
        holiday,
        attendance: date === '2026-12-01' ? { status: 'PRESENT', checkIn: '2026-12-01T03:30:00Z', checkOut: '2026-12-01T12:30:00Z' } : null,
        leaves: date === '2026-12-10' ? [leave(44, 'Ravi Kumar'), leave(45, 'Neha Rao', 'PENDING_HR')] : [],
      } satisfies CalendarDay;
    }),
  };
}

function serveCalendar() {
  const requests: string[] = [];
  serveLeaveBasics();
  server.use(
    http.get('/api/calendar', ({ request }) => {
      const params = new URL(request.url).searchParams;
      requests.push(params.toString());
      return HttpResponse.json(month(params.get('month') ?? ''));
    }),
    http.get('/api/lookups', () => HttpResponse.json({ departments: [{ id: 2, name: 'Finance', code: 'FIN' }], managers: [], leavePolicies: [], workSchedules: [] })),
  );
  return requests;
}

describe('calendar', () => {
  it('[REQ-CAL-02] renders an accessible month grid with holidays, leave and attendance', async () => {
    serveCalendar();
    renderApp('/calendar?month=2026-12', makeUser());
    const grid = await screen.findByRole('grid', { name: 'Month calendar' });
    expect(within(grid).getAllByRole('columnheader').map((cell) => cell.getAttribute('aria-label'))).toEqual([
      'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday', 'Sunday',
    ]);
    expect(within(grid).getByRole('button', { name: 'Wednesday 9 December: Diwali holiday' })).toBeInTheDocument();
    expect(within(grid).getByRole('button', { name: 'Thursday 10 December: 2 on leave' })).toBeInTheDocument();
    expect(within(grid).getByRole('button', { name: 'Tuesday 1 December: present' })).toBeInTheDocument();
    expect(within(grid).getByRole('button', { name: 'Saturday 5 December: weekend' })).toBeInTheDocument();
    expect(within(grid).getByRole('link', { name: 'Casual leave, awaiting hr' })).toHaveAttribute('href', '/leave/requests/45');
  });

  it('[REQ-CAL-02] moves between months with the buttons and keeps the month in the address', async () => {
    const requests = serveCalendar();
    const user = userEvent.setup();
    const { router } = renderApp('/calendar?month=2026-12', makeUser());
    expect(await screen.findByRole('heading', { name: 'December 2026' })).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Next month' }));
    expect(await screen.findByRole('heading', { name: 'January 2027' })).toBeInTheDocument();
    expect(router.state.location.search).toBe('?month=2027-01');
    await user.click(screen.getByRole('button', { name: 'Previous month' }));
    await user.click(screen.getByRole('button', { name: 'Previous month' }));
    expect(await screen.findByRole('heading', { name: 'November 2026' })).toBeInTheDocument();
    expect(requests).toContain('month=2027-01&scope=me');
  });

  it('[REQ-UI-08] is keyboard navigable with one tab stop and arrow, Home, End and Page keys', async () => {
    serveCalendar();
    const user = userEvent.setup();
    renderApp('/calendar?month=2026-12', makeUser());
    const grid = await screen.findByRole('grid');
    const focusable = within(grid).getAllByRole('button').filter((button) => button.tabIndex === 0);
    expect(focusable).toHaveLength(1);

    const tenth = within(grid).getByRole('button', { name: /^Thursday 10 December/ });
    tenth.focus();
    await user.keyboard('{ArrowRight}');
    expect(document.activeElement).toHaveAccessibleName('Friday 11 December');
    await user.keyboard('{ArrowDown}');
    expect(document.activeElement).toHaveAccessibleName('Friday 18 December');
    await user.keyboard('{Home}');
    expect(document.activeElement).toHaveAccessibleName('Monday 14 December');
    await user.keyboard('{End}');
    expect(document.activeElement).toHaveAccessibleName('Sunday 20 December: weekend');
    expect(document.activeElement).toHaveAttribute('tabindex', '0');

    await user.keyboard('{PageDown}');
    expect(await screen.findByRole('heading', { name: 'January 2027' })).toBeInTheDocument();
    await waitFor(() => expect(document.activeElement).toHaveAccessibleName(/^Wednesday 20 January/));

    await user.keyboard('{Enter}');
    expect(await screen.findByRole('dialog')).toHaveTextContent('Wednesday 20 January');
  });

  it('[REQ-UI-07] shows a stacked agenda instead of the grid on phones', async () => {
    serveCalendar();
    const real = window.matchMedia.bind(window);
    const phone = { matches: true, media: MOBILE_QUERY, addEventListener: () => undefined, removeEventListener: () => undefined };
    vi.spyOn(window, 'matchMedia').mockImplementation((query: string) => (query === MOBILE_QUERY ? (phone as unknown as MediaQueryList) : real(query)));
    renderApp('/calendar?month=2026-12', makeUser());
    const agenda = await screen.findByRole('list', { name: 'Agenda' });
    expect(screen.queryByRole('grid')).not.toBeInTheDocument();
    expect(within(agenda).getByText(/Diwali · Public holiday/)).toBeInTheDocument();
    expect(within(agenda).getByRole('link', { name: 'Casual leave, approved' })).toBeInTheDocument();
    expect(within(agenda).getByText('Attendance: Present')).toBeInTheDocument();
  });

  it('[REQ-CAL-02] filters leave by type and status', async () => {
    serveCalendar();
    const user = userEvent.setup();
    renderApp('/calendar?month=2026-12', makeUser());
    const grid = await screen.findByRole('grid');
    await user.click(screen.getByRole('combobox', { name: 'Filter by status' }));
    await user.click(await screen.findByRole('option', { name: 'Pending' }));
    expect(within(grid).getByRole('button', { name: 'Thursday 10 December: 1 on leave' })).toBeInTheDocument();
    await user.click(screen.getByRole('combobox', { name: 'Filter by leave type' }));
    await user.click(await screen.findByRole('option', { name: 'Earned leave' }));
    expect(within(grid).getByRole('button', { name: 'Thursday 10 December' })).toBeInTheDocument();
  });

  it('[REQ-RBAC-03] scopes follow permissions; ?scope=team links open the team view', async () => {
    const requests = serveCalendar();
    const { router, unmount } = renderApp('/calendar?scope=team&month=2026-12', makeUser('MANAGER'));
    await waitFor(() => expect(router.state.location.pathname).toBe('/calendar/team'));
    expect(router.state.location.search).toBe('?month=2026-12');
    expect(await screen.findByRole('link', { name: 'Ravi Kumar, Casual leave, approved' })).toBeInTheDocument();
    const scopes = screen.getByRole('navigation', { name: 'Calendar scope' });
    expect(within(scopes).getAllByRole('link').map((link) => link.textContent)).toEqual(['My calendar', 'Team']);
    expect(requests.at(-1)).toBe('month=2026-12&scope=team');
    unmount();

    renderApp('/calendar/team', makeUser());
    expect(await screen.findByText('You do not have access to this page')).toBeInTheDocument();
  });

  it('[REQ-CAL-02] HR can filter the organisation calendar by department', async () => {
    const requests = serveCalendar();
    const user = userEvent.setup();
    renderApp('/calendar/organisation?month=2026-12', makeUser('HR'));
    await user.click(await screen.findByRole('combobox', { name: 'Filter by department' }));
    await user.click(await screen.findByRole('option', { name: 'Finance' }));
    await waitFor(() => expect(requests.at(-1)).toBe('month=2026-12&scope=org&departmentId=2'));
  });

  it('[REQ-UI-06] shows an error with retry', async () => {
    let calls = 0;
    serveLeaveBasics();
    server.use(
      http.get('/api/calendar', () => {
        calls += 1;
        return calls === 1 ? problem(400, 'VALIDATION_FAILED', 'Use month=YYYY-MM and scope=me, team or org.') : HttpResponse.json(month('2026-12'));
      }),
    );
    const user = userEvent.setup();
    renderApp('/calendar?month=2026-12', makeUser());
    expect(await screen.findByText('The calendar could not be loaded')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByRole('grid')).toBeInTheDocument();
  });
});
