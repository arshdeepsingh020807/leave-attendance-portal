import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import type { Role } from '@/auth/types';
import { problem, server } from '@/test/server';
import { makeUser, renderApp } from '@/test/utils';
import type { Department, DirectoryEntry, EmployeeView } from './api';

const page = <T,>(items: T[], totalItems = items.length) => ({ items, page: 0, size: 20, totalItems, totalPages: Math.max(1, Math.ceil(totalItems / 20)) });

const entry = (id: number, name: string, status: DirectoryEntry['status'] = 'ACTIVE'): DirectoryEntry => ({
  id,
  employeeCode: `EMP-00${id}`,
  name,
  email: `${name.split(' ')[0]?.toLowerCase() ?? 'x'}@acme.test`,
  designation: 'Engineer',
  department: { id: 3, name: 'Engineering' },
  manager: { id: 12, name: 'Arjun Nair' },
  status,
  joiningDate: '2022-07-04',
});

const lookups = {
  departments: [{ id: 3, name: 'Engineering', code: 'ENG' }, { id: 2, name: 'Finance', code: 'FIN' }],
  managers: [{ id: 12, name: 'Arjun Nair' }, { id: 18, name: 'Vikram Mehta' }],
  leavePolicies: [{ id: 1, name: 'Standard' }],
  workSchedules: [{ id: 1, name: 'General shift' }],
};

const ravi: EmployeeView = {
  id: 14,
  employeeCode: 'EMP-0014',
  firstName: 'Ravi',
  lastName: 'Kumar',
  name: 'Ravi Kumar',
  email: 'ravi.kumar@acme.test',
  designation: 'Senior Software Engineer',
  department: { id: 3, name: 'Engineering' },
  manager: { id: 12, name: 'Arjun Nair' },
  joiningDate: '2022-07-04',
  employmentType: 'FULL_TIME',
  status: 'ACTIVE',
  restricted: false,
  details: {
    phone: '+91 98450 11223',
    dateOfBirth: '1991-03-22',
    address: 'Indiranagar, Bengaluru',
    emergencyContactName: 'Lakshmi Kumar',
    emergencyContactPhone: '+91 99000 44556',
    exitDate: null,
    leavePolicy: { id: 1, name: 'Standard' },
    workSchedule: { id: 1, name: 'General shift' },
    roles: ['EMPLOYEE'],
  },
  version: 6,
};

function serveDirectory() {
  const requests: URLSearchParams[] = [];
  server.use(
    http.get('/api/lookups', () => HttpResponse.json(lookups)),
    http.get('/api/employees', ({ request }) => {
      const params = new URL(request.url).searchParams;
      requests.push(params);
      return HttpResponse.json(page([entry(14, 'Ravi Kumar'), entry(15, 'Ananya Iyer')], 124));
    }),
  );
  return requests;
}

describe('employee directory', () => {
  it('[REQ-EMP-02] searches, filters and sorts on the server', async () => {
    const requests = serveDirectory();
    const user = userEvent.setup();
    renderApp('/employees', makeUser());

    expect(await screen.findByRole('link', { name: 'Ravi Kumar' })).toHaveAttribute('href', '/employees/14');
    expect(screen.getByText('Showing 1–20 of 124')).toBeInTheDocument();
    expect(requests[0]?.get('status')).toBe('ACTIVE');
    expect(requests[0]?.get('sort')).toBe('name,asc');

    await user.type(screen.getByRole('searchbox', { name: 'Search name, email or ID' }), 'ravi');
    await waitFor(() => expect(requests.at(-1)?.get('q')).toBe('ravi'));
    await user.click(screen.getByRole('combobox', { name: 'Department' }));
    await user.click(await screen.findByRole('option', { name: 'Finance' }));
    await waitFor(() => expect(requests.at(-1)?.get('departmentId')).toBe('2'));
    await user.click(screen.getByRole('button', { name: 'Joined' }));
    await waitFor(() => expect(requests.at(-1)?.get('sort')).toBe('joiningDate,asc'));
  });

  it.each<[Role, boolean, boolean]>([
    ['EMPLOYEE', false, false],
    ['MANAGER', false, false],
    ['HR', true, true],
    ['ADMIN', true, true],
  ])('[REQ-RBAC-02] %s: status filter %s, add employee %s', async (role, statusFilter, canAdd) => {
    serveDirectory();
    renderApp('/employees', makeUser(role));
    await screen.findByRole('link', { name: 'Ravi Kumar' });
    expect(Boolean(screen.queryByRole('combobox', { name: 'Status' }))).toBe(statusFilter);
    expect(Boolean(screen.queryByRole('link', { name: 'Add employee' }))).toBe(canAdd);
  });

  it('[REQ-UI-06] shows an error with retry and an empty state', async () => {
    let fail = true;
    server.use(
      http.get('/api/lookups', () => HttpResponse.json(lookups)),
      http.get('/api/employees', () => (fail ? problem(503, 'INTERNAL', 'The directory is unavailable.') : HttpResponse.json(page([])))),
    );
    const user = userEvent.setup();
    renderApp('/employees', makeUser());
    expect(await screen.findByText('The directory is unavailable.', {}, { timeout: 3000 })).toBeInTheDocument();
    fail = false;
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByText('No people found')).toBeInTheDocument();
  });
});

describe('employee profile', () => {
  it('[REQ-RBAC-02] shows only the public card, with an explanation, when details are restricted', async () => {
    server.use(http.get('/api/employees/:id', () => HttpResponse.json({ ...ravi, restricted: true, details: null })));
    renderApp('/employees/14', makeUser());
    expect(await screen.findByRole('heading', { level: 1, name: 'Ravi Kumar' })).toBeInTheDocument();
    expect(screen.getByText(/You are seeing Ravi's public directory card/)).toBeInTheDocument();
    expect(screen.queryByRole('tab')).not.toBeInTheDocument();
    expect(screen.queryByText('+91 98450 11223')).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Edit employee' })).not.toBeInTheDocument();
    expect(screen.getAllByRole('link', { name: 'Arjun Nair' })[0]).toHaveAttribute('href', '/employees/12');
  });

  it('[REQ-RBAC-03] gives the direct manager attendance and leave tabs', async () => {
    const months: string[] = [];
    server.use(
      http.get('/api/employees/:id', () => HttpResponse.json(ravi)),
      http.get('/api/attendance/employees/:id', ({ params }) => {
        months.push(String(params.id));
        return HttpResponse.json({ month: '2026-11', employee: { id: 14, name: 'Ravi Kumar' }, days: [], summary: { workingDays: 20, present: 18, halfDays: 0, shortDays: 0, workedHolidays: 0, absent: 2, leaveDays: 0, late: 1, earlyDepartures: 0, missingCheckouts: 0, workedMinutes: 9000, averageMinutesPerDay: 500 } });
      }),
      http.get('/api/leave-balances', ({ request }) => {
        expect(new URL(request.url).searchParams.get('employeeId')).toBe('14');
        return HttpResponse.json([
          { balanceId: 1, leaveType: { id: 1, code: 'CL', name: 'Casual Leave', color: '#0f766e', paid: true, requiresBalance: true }, year: 2026, allocated: 12, carried: 0, adjusted: 0, used: 4, pending: 1, available: 7 },
          { balanceId: 2, leaveType: { id: 5, code: 'UL', name: 'Unpaid Leave', color: '#52525b', paid: false, requiresBalance: false }, year: 2026, allocated: 0, carried: 0, adjusted: 0, used: 0, pending: 0, available: null },
        ]);
      }),
    );
    const user = userEvent.setup();
    renderApp('/employees/14', makeUser('MANAGER', { employeeId: 12 }));
    await user.click(await screen.findByRole('tab', { name: 'Personal details' }));
    expect(await screen.findByText('+91 98450 11223')).toBeInTheDocument();
    await user.click(screen.getByRole('tab', { name: 'Attendance' }));
    expect(await screen.findByText('of 20 working days')).toBeInTheDocument();
    expect(months).toEqual(['14']);
    await user.click(screen.getByRole('tab', { name: 'Leave' }));
    expect(await screen.findByText('Casual Leave')).toBeInTheDocument();
    expect(screen.getByText('Not tracked')).toBeInTheDocument();
  });

  it('[REQ-RBAC-02] gives an administrator details but no attendance or leave tabs', async () => {
    server.use(http.get('/api/employees/:id', () => HttpResponse.json(ravi)));
    renderApp('/employees/14', makeUser('ADMIN'));
    expect(await screen.findByRole('tab', { name: 'Personal details' })).toBeInTheDocument();
    expect(screen.queryByRole('tab', { name: 'Attendance' })).not.toBeInTheDocument();
    expect(screen.queryByRole('tab', { name: 'Leave' })).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Edit employee' })).toHaveAttribute('href', '/employees/14/edit');
  });

  it('[REQ-UI-09] explains a missing employee', async () => {
    server.use(http.get('/api/employees/:id', () => problem(404, 'NOT_FOUND', 'Employee was not found.')));
    renderApp('/employees/999', makeUser());
    expect(await screen.findByText('Employee not found')).toBeInTheDocument();
  });
});

describe('editing an employee', () => {
  it('[REQ-EMP-01] [REQ-EMP-04] sends every HR field with the version and shows manager-rule errors on the manager field', async () => {
    const puts: unknown[] = [];
    let reply: () => Response = () => problem(422, 'BUSINESS_RULE', 'Vikram Mehta already reports to this employee, directly or indirectly, so cannot be their manager.');
    server.use(
      http.get('/api/lookups', () => HttpResponse.json(lookups)),
      http.get('/api/employees/:id', () => HttpResponse.json(ravi)),
      http.put('/api/employees/:id', async ({ request }) => {
        puts.push(await request.json());
        return reply();
      }),
    );
    const user = userEvent.setup();
    const { router } = renderApp('/employees/14/edit', makeUser('HR'));

    const manager = await screen.findByRole('combobox', { name: /Reporting manager/ });
    await user.click(manager);
    await user.type(screen.getByRole('searchbox', { name: 'Search managers' }), 'vik');
    await user.click(await screen.findByRole('option', { name: 'Vikram Mehta' }));
    await user.click(screen.getByRole('button', { name: 'Save changes' }));

    expect(await screen.findByText(/already reports to this employee/)).toBeInTheDocument();
    expect(manager).toHaveAttribute('aria-invalid', 'true');
    expect(puts[0]).toEqual({
      firstName: 'Ravi',
      lastName: 'Kumar',
      email: 'ravi.kumar@acme.test',
      employeeCode: 'EMP-0014',
      designation: 'Senior Software Engineer',
      departmentId: 3,
      managerId: 18,
      joiningDate: '2022-07-04',
      employmentType: 'FULL_TIME',
      leavePolicyId: 1,
      workScheduleId: 1,
      version: 6,
    });

    reply = () => problem(409, 'STALE_VERSION', 'This record was changed by someone else.');
    await user.click(screen.getByRole('button', { name: 'Save changes' }));
    expect(await screen.findByText(/Someone else changed this employee/)).toBeInTheDocument();

    reply = () => HttpResponse.json({ ...ravi, manager: { id: 18, name: 'Vikram Mehta' }, version: 7 });
    await user.click(screen.getByRole('button', { name: 'Save changes' }));
    expect(await screen.findByText('Employee updated')).toBeInTheDocument();
    await waitFor(() => expect(router.state.location.pathname).toBe('/employees/14'));
  });

  it('[REQ-RBAC-05] is forbidden without EMPLOYEE_MANAGE', async () => {
    renderApp('/employees/14/edit', makeUser('MANAGER'));
    expect(await screen.findByRole('heading', { name: 'You do not have access to this page' })).toBeInTheDocument();
  });
});

describe('adding an employee', () => {
  async function fill(user: ReturnType<typeof userEvent.setup>) {
    await user.type(await screen.findByRole('textbox', { name: /First name/ }), 'Aditi');
    await user.type(screen.getByRole('textbox', { name: /Last name/ }), 'Rao');
    await user.type(screen.getByRole('textbox', { name: /Work email/ }), 'aditi.rao@acme.test');
    await user.type(screen.getByRole('textbox', { name: /Employee ID/ }), 'EMP-0140');
    await user.type(screen.getByRole('textbox', { name: /Designation/ }), 'Product Analyst');
    await user.click(screen.getByRole('combobox', { name: /Department/ }));
    await user.click(await screen.findByRole('option', { name: 'Engineering (ENG)' }));
    await user.type(screen.getByLabelText(/Joining date/), '2026-12-01');
  }

  it('[REQ-UI-05] validates required fields and shows server field errors', async () => {
    let posts = 0;
    server.use(
      http.get('/api/lookups', () => HttpResponse.json(lookups)),
      http.post('/api/employees', () => {
        posts += 1;
        return problem(409, 'DUPLICATE', 'An account with this email already exists.');
      }),
    );
    const user = userEvent.setup();
    renderApp('/employees/new', makeUser('HR'));
    await user.click(await screen.findByRole('button', { name: 'Create employee' }));
    expect(await screen.findByText('Enter a first name.')).toBeInTheDocument();
    expect(screen.getByText('Use 3 to 20 letters, digits or hyphens.')).toBeInTheDocument();
    expect(screen.getByText('Choose a department.')).toBeInTheDocument();
    expect(posts).toBe(0);
    expect(screen.queryByText('Roles')).not.toBeInTheDocument();

    await fill(user);
    await user.click(screen.getByRole('button', { name: 'Create employee' }));
    expect(await screen.findByText('An account with this email already exists.')).toBeInTheDocument();
    expect(screen.getByRole('textbox', { name: /Work email/ })).toHaveAttribute('aria-invalid', 'true');
  });

  it('[REQ-EMP-01] [REQ-RBAC-06] assigns roles when allowed and shows the one-time setup link', async () => {
    const posts: unknown[] = [];
    server.use(
      http.get('/api/lookups', () => HttpResponse.json(lookups)),
      http.post('/api/employees', async ({ request }) => {
        posts.push(await request.json());
        return HttpResponse.json(
          { employee: { ...ravi, id: 40, firstName: 'Aditi', name: 'Aditi Rao', email: 'aditi.rao@acme.test' }, setupUrl: 'https://leavedesk.test/reset-password?token=abc123', setupExpiresAt: '2026-11-30T08:42:00Z' },
          { status: 201 },
        );
      }),
    );
    const user = userEvent.setup();
    renderApp('/employees/new', makeUser('ADMIN'));
    await fill(user);
    expect(screen.getByRole('checkbox', { name: 'Employee' })).toBeDisabled();
    await user.click(screen.getByRole('checkbox', { name: 'Manager' }));
    await user.click(screen.getByRole('button', { name: 'Create employee' }));

    expect(await screen.findByRole('heading', { name: 'Aditi Rao has been added' })).toBeInTheDocument();
    expect(screen.getByRole('textbox', { name: 'Account setup link' })).toHaveValue('https://leavedesk.test/reset-password?token=abc123');
    expect(screen.getByText(/This link is shown only once/)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'View profile' })).toHaveAttribute('href', '/employees/40');
    expect(posts[0]).toMatchObject({ email: 'aditi.rao@acme.test', employeeCode: 'EMP-0140', departmentId: 3, managerId: null, leavePolicyId: null, workScheduleId: null, roles: ['EMPLOYEE', 'MANAGER'] });

    await user.click(screen.getByRole('button', { name: 'Copy link' }));
    expect(await navigator.clipboard.readText()).toBe('https://leavedesk.test/reset-password?token=abc123');
    expect(await screen.findByText('Link copied')).toBeInTheDocument();
  });
});

const departments: Department[] = [
  { id: 3, code: 'ENG', name: 'Engineering', description: 'Platform and product engineering.', head: { id: 12, name: 'Arjun Nair' }, active: true, headcount: 46, version: 4 },
  { id: 6, code: 'LEGAL', name: 'Legal', description: null, head: null, active: false, headcount: 0, version: 1 },
];

describe('departments', () => {
  it('[REQ-EMP-06] lists departments for everyone and hides management without DEPARTMENT_MANAGE', async () => {
    server.use(http.get('/api/departments', () => HttpResponse.json(departments)));
    const user = userEvent.setup();
    renderApp('/departments', makeUser());
    expect(await screen.findByRole('link', { name: 'Engineering' })).toHaveAttribute('href', '/departments/3');
    expect(screen.queryByText('Legal')).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'New department' })).not.toBeInTheDocument();
    await user.click(screen.getByRole('combobox', { name: 'Status' }));
    await user.click(await screen.findByRole('option', { name: 'All statuses' }));
    expect(screen.getByRole('link', { name: 'Legal' })).toBeInTheDocument();
  });

  it('[REQ-EMP-06] creates a department with validation and explains DEPARTMENT_IN_USE', async () => {
    const posts: unknown[] = [];
    server.use(
      http.get('/api/departments', () => HttpResponse.json(departments)),
      http.get('/api/employees', () => HttpResponse.json(page([]))),
      http.post('/api/departments', async ({ request }) => {
        posts.push(await request.json());
        return HttpResponse.json(departments[0], { status: 201 });
      }),
      http.patch('/api/departments/:id/status', () => problem(409, 'DEPARTMENT_IN_USE', 'Move this department first.')),
    );
    const user = userEvent.setup();
    renderApp('/departments', makeUser('ADMIN'));
    await user.click(await screen.findByRole('button', { name: 'New department' }));
    const dialog = await screen.findByRole('dialog', { name: 'New department' });
    await user.type(within(dialog).getByRole('textbox', { name: /Code/ }), '9X');
    await user.click(within(dialog).getByRole('button', { name: 'Create department' }));
    expect(await within(dialog).findByText('Use 2 to 10 letters or digits, starting with a letter.')).toBeInTheDocument();
    expect(within(dialog).getByText('Enter a department name.')).toBeInTheDocument();
    await user.clear(within(dialog).getByRole('textbox', { name: /Code/ }));
    await user.type(within(dialog).getByRole('textbox', { name: /Code/ }), 'ops');
    await user.type(within(dialog).getByRole('textbox', { name: /Name/ }), 'Operations');
    await user.click(within(dialog).getByRole('button', { name: 'Create department' }));
    expect(await screen.findByText('Department created')).toBeInTheDocument();
    expect(posts).toEqual([{ code: 'ops', name: 'Operations', description: null, headEmployeeId: null }]);

    await user.click(screen.getByRole('button', { name: 'Deactivate Engineering' }));
    const confirm = await screen.findByRole('alertdialog', { name: 'Deactivate Engineering?' });
    await user.click(within(confirm).getByRole('button', { name: 'Deactivate' }));
    expect(await within(confirm).findByText('Engineering still has 46 active employees. Move them to another department first.')).toBeInTheDocument();
  });

  it('[REQ-EMP-06] shows a department with its members', async () => {
    const requests: string[] = [];
    server.use(
      http.get('/api/departments', () => HttpResponse.json(departments)),
      http.get('/api/employees', ({ request }) => {
        requests.push(new URL(request.url).searchParams.get('departmentId') ?? '');
        return HttpResponse.json(page([entry(14, 'Ravi Kumar')]));
      }),
    );
    renderApp('/departments/3', makeUser());
    expect(await screen.findByRole('heading', { level: 1, name: /Engineering/ })).toBeInTheDocument();
    expect(await screen.findByRole('link', { name: 'Ravi Kumar' })).toBeInTheDocument();
    expect(requests).toEqual(['3']);
  });

  it('[REQ-UI-09] explains an unknown department', async () => {
    server.use(http.get('/api/departments', () => HttpResponse.json(departments)));
    renderApp('/departments/99', makeUser());
    expect(await screen.findByText('Department not found')).toBeInTheDocument();
  });
});
