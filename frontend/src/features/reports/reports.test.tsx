import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { problem, server } from '@/test/server';
import { makeUser, renderApp } from '@/test/utils';
import type { ReportData, ReportInfo } from './api';

const allReports: ReportInfo[] = [
  { key: 'monthly-attendance', title: 'Monthly attendance report', filters: ['PERIOD', 'EMPLOYEE', 'DEPARTMENT'] },
  { key: 'department-summary', title: 'Department attendance summary', filters: ['PERIOD', 'DEPARTMENT'] },
  { key: 'leave-balances', title: 'Leave balance report', filters: ['YEAR', 'EMPLOYEE', 'DEPARTMENT', 'LEAVE_TYPE'] },
  { key: 'approval-history', title: 'Leave approval history', filters: ['PERIOD', 'EMPLOYEE', 'DEPARTMENT', 'LEAVE_TYPE', 'STATUS'] },
];

function report(page = 0): ReportData {
  return {
    type: 'monthly-attendance',
    title: 'Monthly attendance report',
    from: '2026-10-01',
    to: '2026-10-31',
    organisation: { name: 'Meridian Systems', address: null },
    generatedAt: '2026-11-27T13:22:05+05:30',
    generatedBy: 'Nandini Rao',
    filters: [
      { label: 'Period', value: '1 Oct 2026 – 31 Oct 2026' },
      { label: 'Employees', value: 'Whole organisation' },
    ],
    summary: [
      { label: 'Employees', value: 148 },
      { label: 'Worked hours', value: 20418.75 },
      { label: 'Attendance rate (%)', value: '–' },
    ],
    columns: [
      { key: 'employee', label: 'Employee', type: 'TEXT' },
      { key: 'date', label: 'Date', type: 'DATE' },
      { key: 'checkIn', label: 'Check-in', type: 'TIME' },
      { key: 'time', label: 'Time', type: 'DATETIME' },
      { key: 'workedHours', label: 'Worked hours', type: 'NUMBER' },
    ],
    rows: {
      items: [
        page === 0
          ? { employee: 'Meera Pillai', date: '2026-10-05', checkIn: '09:41', time: '2026-10-05 18:02', workedHours: 1234.5 }
          : { employee: 'Vikram Singh', date: '2026-10-06', checkIn: null, time: null, workedHours: null },
      ],
      page,
      size: 50,
      totalItems: 51,
      totalPages: 2,
    },
  };
}

/** Serves the report list and preview and records each preview query string. */
function serveReports(list: ReportInfo[] = allReports) {
  const previews: string[] = [];
  server.use(
    http.get('/api/reports', () => HttpResponse.json(list)),
    http.get('/api/reports/:type', ({ request }) => {
      const params = new URL(request.url).searchParams;
      previews.push(params.toString());
      return HttpResponse.json(report(Number(params.get('page'))));
    }),
    http.get('/api/lookups', () =>
      HttpResponse.json({ departments: [{ id: 2, code: 'FIN', name: 'Finance' }, { id: 3, code: 'SAL', name: 'Sales' }], managers: [], workSchedules: [], leavePolicies: [] }),
    ),
    http.get('/api/leave-types', () => HttpResponse.json([{ id: 1, name: 'Casual leave', color: '#2563eb' }])),
  );
  return previews;
}

const labels = () => screen.getAllByText((_, element) => element?.tagName === 'LABEL').map((label) => label.textContent);

describe('report picker', () => {
  it('[REQ-RPT-12] lists only the reports the server allows, with descriptions and filters', async () => {
    serveReports([allReports[0] as ReportInfo]);
    renderApp('/reports', makeUser());
    const link = await screen.findByRole('link', { name: /Monthly attendance report/ });
    expect(link).toHaveAttribute('href', '/reports?type=monthly-attendance');
    expect(link).toHaveTextContent('Filter by period, employee, department');
    expect(screen.getAllByRole('link', { name: /report|summary|history/i }).filter((item) => item.getAttribute('href')?.startsWith('/reports?'))).toHaveLength(1);
    expect(screen.getByText(/Reports cover your own records/)).toBeInTheDocument();
  });

  it('[REQ-RPT-12] explains an unknown report in a link', async () => {
    serveReports();
    renderApp('/reports?type=payroll', makeUser('HR'));
    expect(await screen.findByText(/That report does not exist or is not available to you/)).toBeInTheDocument();
  });
});

describe('report filters', () => {
  it.each([
    ['monthly-attendance', 'HR', ['Period', 'Month', 'Employee', 'Department']],
    ['leave-balances', 'HR', ['Year', 'Employee', 'Department', 'Leave type']],
    ['approval-history', 'HR', ['Period', 'Month', 'Employee', 'Department', 'Leave type', 'Status']],
    ['monthly-attendance', 'EMPLOYEE', ['Period', 'Month']],
  ] as const)('[REQ-RPT-01] [REQ-RPT-05] [REQ-RPT-09] renders the filters %s accepts for %s', async (type, role, expected) => {
    serveReports();
    renderApp(`/reports?type=${type}`, makeUser(role));
    await screen.findByRole('heading', { level: 1, name: /report|history/ });
    await waitFor(() => expect(labels()).toEqual(expected));
  });

  it('[REQ-RPT-13] validates a custom range before sending it and keeps it in the URL', async () => {
    const previews = serveReports();
    const user = userEvent.setup();
    const { router } = renderApp('/reports?type=monthly-attendance', makeUser('HR'));
    await user.click(await screen.findByRole('combobox', { name: 'Period' }));
    await user.click(await screen.findByRole('option', { name: 'Custom range' }));

    const from = screen.getByLabelText('From');
    const to = screen.getByLabelText('To');
    await user.type(from, '2026-10-10');
    await user.type(to, '2026-10-01');
    await user.click(screen.getByRole('button', { name: 'Apply dates' }));
    expect(screen.getByText('The end date must be on or after the start date.')).toBeInTheDocument();

    await user.clear(to);
    await user.type(to, '2027-10-11');
    await user.click(screen.getByRole('button', { name: 'Apply dates' }));
    expect(screen.getByText('Choose a range of at most 366 days.')).toBeInTheDocument();
    expect(previews.some((query) => query.includes('from='))).toBe(false);

    await user.clear(to);
    await user.type(to, '2026-10-31');
    await user.click(screen.getByRole('button', { name: 'Apply dates' }));
    await waitFor(() => expect(previews).toContain('from=2026-10-10&to=2026-10-31&page=0&size=50'));
    expect(new URLSearchParams(router.state.location.search).get('from')).toBe('2026-10-10');
  });

  it('[REQ-RPT-12] searches only the manager’s team for the employee filter', async () => {
    const searches: string[] = [];
    const previews = serveReports();
    server.use(
      http.get('/api/employees', ({ request }) => {
        searches.push(new URL(request.url).searchParams.toString());
        return HttpResponse.json({
          items: [{ id: 23, name: 'Meera Pillai', employeeCode: 'MS-1028', designation: 'Engineer', department: { id: 1, name: 'Platform' } }],
          page: 0,
          size: 8,
          totalItems: 1,
          totalPages: 1,
        });
      }),
    );
    const user = userEvent.setup();
    renderApp('/reports?type=monthly-attendance', makeUser('MANAGER'));
    await user.click(await screen.findByRole('button', { name: 'Employee: All employees' }));
    expect(await screen.findByRole('button', { name: /Priya Sharma \(me\)/ })).toBeInTheDocument();
    await user.click(await screen.findByRole('button', { name: /Meera Pillai/ }));
    expect(searches[0]).toBe('page=0&size=8&managerId=11');
    await waitFor(() => expect(previews.at(-1)).toBe('employeeId=23&page=0&size=50'));
  });

  it('[REQ-RPT-12] explains when the directory cannot be searched', async () => {
    serveReports();
    server.use(http.get('/api/employees', () => problem(403, 'FORBIDDEN', 'You do not have permission to perform this action.')));
    const user = userEvent.setup();
    renderApp('/reports?type=monthly-attendance', makeUser('HR'));
    await user.click(await screen.findByRole('button', { name: 'Employee: All employees' }));
    expect(await screen.findByText(/You cannot search the employee directory/)).toBeInTheDocument();
  });
});

describe('report preview and export', () => {
  beforeEach(() => {
    URL.createObjectURL = vi.fn(() => 'blob:report');
    URL.revokeObjectURL = vi.fn();
  });

  it('[REQ-RPT-13] [REQ-UI-06] restores a shared link, formats cells by type and paginates on the server', async () => {
    const previews = serveReports();
    const user = userEvent.setup();
    const { router } = renderApp('/reports?type=monthly-attendance&month=2026-10&departmentId=2', makeUser('HR'));

    const table = await screen.findByRole('table', { name: 'Monthly attendance report preview' });
    expect(previews[0]).toBe('month=2026-10&departmentId=2&page=0&size=50');
    expect(screen.getByRole('combobox', { name: 'Month' })).toHaveTextContent('October 2026');
    await waitFor(() => expect(screen.getByRole('combobox', { name: 'Department' })).toHaveTextContent('Finance'));

    const cells = within(table).getAllByRole('cell');
    expect(cells.map((cell) => cell.textContent)).toEqual(['Meera Pillai', '5 Oct 2026', '09:41', '5 Oct 2026, 18:02', '1,234.5']);
    expect(cells[4]).toHaveClass('text-right');
    expect(screen.getByRole('list', { name: 'Report summary' })).toHaveTextContent('Employees148Worked hours20,418.75Attendance rate (%)–');

    await user.click(screen.getByRole('button', { name: 'Next page' }));
    expect(await within(table).findByText('Vikram Singh')).toBeInTheDocument();
    expect(within(table).getAllByRole('cell').map((cell) => cell.textContent)).toEqual(['Vikram Singh', '6 Oct 2026', '–', '–', '–']);
    expect(previews.at(-1)).toBe('month=2026-10&departmentId=2&page=1&size=50');
    expect(router.state.location.search).toBe('?type=monthly-attendance&month=2026-10&departmentId=2&page=1');
  });

  it('[REQ-RPT-13] downloads CSV and PDF with exactly the previewed filters', async () => {
    const downloads: string[] = [];
    serveReports();
    server.use(
      http.get('/api/reports/:type', ({ request }) => {
        const params = new URL(request.url).searchParams;
        if (!params.has('format')) return HttpResponse.json(report());
        downloads.push(`${new URL(request.url).pathname}?${params.toString()}`);
        return new HttpResponse('a,b', { headers: { 'Content-Disposition': 'attachment; filename="leavedesk-monthly-attendance-2026-10.csv"' } });
      }),
    );
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => undefined);
    const user = userEvent.setup();
    renderApp('/reports?type=monthly-attendance&month=2026-10&departmentId=2&page=1&status=APPROVED', makeUser('HR'));
    await user.click(await screen.findByRole('button', { name: 'Download CSV' }));
    await user.click(screen.getByRole('button', { name: 'Download PDF' }));
    await waitFor(() =>
      expect(downloads).toEqual([
        '/api/reports/monthly-attendance?month=2026-10&departmentId=2&format=csv',
        '/api/reports/monthly-attendance?month=2026-10&departmentId=2&format=pdf',
      ]),
    );
    expect(click).toHaveBeenCalledTimes(2);
  });

  it('[REQ-RPT-13] explains a report that is too large to export', async () => {
    serveReports();
    server.use(
      http.get('/api/reports/:type', ({ request }) =>
        new URL(request.url).searchParams.has('format')
          ? problem(422, 'REPORT_TOO_LARGE', 'This report would have more than 20,000 rows. Narrow the dates or filters.')
          : HttpResponse.json(report()),
      ),
    );
    const user = userEvent.setup();
    renderApp('/reports?type=monthly-attendance', makeUser('HR'));
    await user.click(await screen.findByRole('button', { name: 'Download CSV' }));
    expect(await screen.findByText('This report is too large')).toBeInTheDocument();
    expect(screen.getByText(/Try a shorter period, or filter by department or employee/)).toBeInTheDocument();
  });

  it.each([
    [problem(422, 'INVALID_DATE_RANGE', 'Choose a start date…'), 'Check the dates', /at most 366 days apart/],
    [problem(403, 'FORBIDDEN', 'You do not have permission to perform this action.'), 'Not available to you', /Reports cover you and your direct reports/],
  ])('[REQ-RPT-12] explains a refused preview (%#)', async (response, title, message) => {
    serveReports();
    server.use(http.get('/api/reports/:type', () => response));
    renderApp('/reports?type=monthly-attendance&from=2026-10-01&to=2026-10-31', makeUser('MANAGER'));
    expect((await screen.findByText(title)).parentElement).toHaveTextContent(message);
  });

  it('[REQ-RPT-03] charts department attendance rates from a complete result', async () => {
    serveReports();
    server.use(
      http.get('/api/reports/department-summary', () =>
        HttpResponse.json({
          ...report(),
          type: 'department-summary',
          columns: [
            { key: 'department', label: 'Department', type: 'TEXT' },
            { key: 'attendanceRate', label: 'Attendance rate (%)', type: 'NUMBER' },
          ],
          rows: { items: [{ department: 'Sales', attendanceRate: 96.5 }, { department: 'Finance', attendanceRate: 99.6 }], page: 0, size: 50, totalItems: 2, totalPages: 1 },
        }),
      ),
    );
    renderApp('/reports?type=department-summary', makeUser('HR'));
    expect(await screen.findByRole('list', { name: 'Attendance rate by department' })).toHaveTextContent('Finance99.6%Sales96.5%');
  });

  it('[REQ-UI-06] shows an empty preview with guidance', async () => {
    serveReports();
    server.use(
      http.get('/api/reports/:type', () =>
        HttpResponse.json({ ...report(), summary: [], rows: { items: [], page: 0, size: 50, totalItems: 0, totalPages: 0 } }),
      ),
    );
    renderApp('/reports?type=monthly-attendance', makeUser('HR'));
    expect(await screen.findByText('No rows for these filters')).toBeInTheDocument();
  });
});
