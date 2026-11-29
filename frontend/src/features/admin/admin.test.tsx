import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { problem, server } from '@/test/server';
import { makeUser, renderApp } from '@/test/utils';
import { AuditDiff, humanise } from './AuditLogPage';
import { timeZoneOptions } from './SettingsPage';

const page = <T,>(items: T[], totalItems = items.length) => ({ items, page: 0, size: 20, totalItems, totalPages: Math.max(1, Math.ceil(totalItems / 20)) });

const arjun = { userId: 30, employeeId: 12, email: 'arjun.nair@acme.test', name: 'Arjun Nair', employeeCode: 'EMP-0012', department: 'Engineering', roles: ['EMPLOYEE', 'MANAGER', 'ADMIN'], active: true, lastLoginAt: null };

function serveUsers() {
  const requests: URLSearchParams[] = [];
  server.use(
    http.get('/api/users', ({ request }) => {
      requests.push(new URL(request.url).searchParams);
      return HttpResponse.json(page([arjun], 128));
    }),
  );
  return requests;
}

async function openAction(user: ReturnType<typeof userEvent.setup>, name: string) {
  (await screen.findByRole('button', { name: 'Actions for Arjun Nair' })).focus();
  await user.keyboard('{Enter}');
  await user.click(await screen.findByRole('menuitem', { name }));
}

describe('users & access', () => {
  it('[REQ-RBAC-06] filters users on the server', async () => {
    const requests = serveUsers();
    const user = userEvent.setup();
    renderApp('/admin/users', makeUser('ADMIN'));
    expect(await screen.findByText('Showing 1–20 of 128')).toBeInTheDocument();
    expect(requests[0]?.get('active')).toBe('true');
    await user.click(screen.getByRole('combobox', { name: 'Role' }));
    await user.click(await screen.findByRole('option', { name: 'HR' }));
    await waitFor(() => expect(requests.at(-1)?.get('role')).toBe('HR'));
    await user.type(screen.getByRole('searchbox'), 'arj');
    await waitFor(() => expect(requests.at(-1)?.get('q')).toBe('arj'));
  });

  it('[REQ-EMP-05] [REQ-AUTH-10] explains deactivation and lists the direct reports that block it', async () => {
    serveUsers();
    let patched = 0;
    server.use(
      http.patch('/api/users/:id/status', () => {
        patched += 1;
        return problem(409, 'HAS_DIRECT_REPORTS', 'Reassign this employee\'s direct reports first.', { directReports: ['Ravi Kumar'] });
      }),
      http.get('/api/employees', ({ request }) => {
        expect(new URL(request.url).searchParams.get('managerId')).toBe('12');
        return HttpResponse.json(page([{ id: 14, employeeCode: 'EMP-0014', name: 'Ravi Kumar', email: 'ravi@acme.test', designation: 'Engineer', department: { id: 3, name: 'Engineering' }, manager: null, status: 'ACTIVE', joiningDate: '2022-07-04' }]));
      }),
    );
    const user = userEvent.setup();
    renderApp('/admin/users', makeUser('ADMIN'));
    await openAction(user, 'Deactivate account');

    const dialog = await screen.findByRole('dialog', { name: 'Deactivate Arjun Nair?' });
    expect(dialog).toHaveTextContent('ends every session immediately and blocks sign-in');
    expect(dialog).toHaveTextContent('cancels their pending leave requests');
    expect(dialog).toHaveTextContent('reverses approved leave that has not started yet');
    expect(patched).toBe(0);
    await user.click(within(dialog).getByRole('button', { name: 'Deactivate account' }));
    expect(await within(dialog).findByText('Arjun Nair still manages active employees.')).toBeInTheDocument();
    expect(await within(dialog).findByRole('link', { name: 'Ravi Kumar' })).toHaveAttribute('href', '/employees/14/edit');
  });

  it('[REQ-RBAC-06] keeps Employee, saves roles and explains LAST_ADMIN', async () => {
    serveUsers();
    const bodies: unknown[] = [];
    server.use(
      http.put('/api/users/:id/roles', async ({ request }) => {
        bodies.push(await request.json());
        return problem(409, 'LAST_ADMIN', 'At least one active administrator must remain.');
      }),
    );
    const user = userEvent.setup();
    renderApp('/admin/users', makeUser('ADMIN'));
    await openAction(user, 'Change roles');

    const dialog = await screen.findByRole('dialog', { name: 'Roles for Arjun Nair' });
    const employee = within(dialog).getByRole('checkbox', { name: 'Employee' });
    expect(employee).toBeChecked();
    expect(employee).toBeDisabled();
    expect(within(dialog).getByRole('button', { name: 'Save roles' })).toBeDisabled();
    await user.click(within(dialog).getByRole('checkbox', { name: 'Administrator' }));
    await user.click(within(dialog).getByRole('button', { name: 'Save roles' }));
    expect(await within(dialog).findByText(/This is the last active administrator/)).toBeInTheDocument();
    expect(bodies).toEqual([{ roles: ['EMPLOYEE', 'MANAGER'] }]);
  });

  it('[REQ-AUTH-05] issues a copyable reset link after confirmation', async () => {
    serveUsers();
    let issued = 0;
    server.use(
      http.post('/api/users/:id/reset-link', () => {
        issued += 1;
        return HttpResponse.json({ resetUrl: 'https://leavedesk.test/reset-password?token=xyz', expiresAt: '2026-11-27T09:30:00Z' });
      }),
    );
    const user = userEvent.setup();
    renderApp('/admin/users', makeUser('ADMIN'));
    await openAction(user, 'Issue password reset link');
    const dialog = await screen.findByRole('dialog', { name: 'Issue a reset link for Arjun Nair?' });
    expect(issued).toBe(0);
    await user.dblClick(within(dialog).getByRole('button', { name: 'Issue link' }));
    expect(await screen.findByRole('textbox', { name: 'Reset link for arjun.nair@acme.test' })).toHaveValue('https://leavedesk.test/reset-password?token=xyz');
    expect(screen.getByText(/This link is shown only once/)).toBeInTheDocument();
    expect(issued).toBe(1);
  });

  it('[REQ-RBAC-05] is forbidden for HR', async () => {
    renderApp('/admin/users', makeUser('HR'));
    expect(await screen.findByRole('heading', { name: 'You do not have access to this page' })).toBeInTheDocument();
  });
});

describe('roles & permissions', () => {
  it('[REQ-RBAC-01] shows the read-only matrix with user counts', async () => {
    server.use(
      http.get('/api/roles', () =>
        HttpResponse.json({
          permissions: [{ code: 'SELF_SERVICE', description: 'Use self-service' }, { code: 'USER_MANAGE', description: 'Manage user accounts' }],
          roles: [
            { code: 'EMPLOYEE', name: 'Employee', description: 'Everyone.', permissions: [{ code: 'SELF_SERVICE', description: 'Use self-service' }], userCount: 124 },
            { code: 'ADMIN', name: 'Administrator', description: 'Access.', permissions: [{ code: 'USER_MANAGE', description: 'Manage user accounts' }], userCount: 1 },
          ],
        }),
      ),
    );
    renderApp('/admin/roles', makeUser('ADMIN'));
    expect(await screen.findByText('124 people')).toBeInTheDocument();
    expect(screen.getByText('1 person')).toBeInTheDocument();
    expect(screen.getByText(/Roles are fixed by design/)).toBeInTheDocument();
    const row = screen.getByRole('row', { name: /Manage user accounts/ });
    expect(within(row).getAllByText(/granted/i).map((cell) => cell.textContent)).toEqual(['Not granted', 'Granted']);
    expect(screen.queryByRole('checkbox')).not.toBeInTheDocument();
  });
});

const settings = { name: 'Acme Analytics', address: null, timezone: 'Asia/Kolkata', holidayReminderDays: 3, correctionWindowDays: 30, compOffValidityDays: 90, recalcOnHolidayChange: true, version: 7 };

describe('organisation settings', () => {
  it('[REQ-EMP-08] lists IANA time zones with UTC and the saved zone', () => {
    const options = timeZoneOptions('Asia/Kolkata');
    const values = options.map((option) => option.value);
    expect(values).toContain('Europe/London');
    expect(values).toContain('UTC');
    expect(values).toContain('Asia/Kolkata');
    expect(values).toEqual([...values].sort((a, b) => a.localeCompare(b)));
    expect(options.find((option) => option.value === 'Asia/Kolkata')?.detail).toBe('UTC+5:30');
  });

  it('[REQ-EMP-08] picks a time zone from a searchable list and saves with the version', async () => {
    const puts: unknown[] = [];
    let reply: () => Response = () => problem(409, 'STALE_VERSION', 'Changed.');
    server.use(
      http.get('/api/settings', () => HttpResponse.json(settings)),
      http.put('/api/settings', async ({ request }) => {
        puts.push(await request.json());
        return reply();
      }),
    );
    const user = userEvent.setup();
    renderApp('/admin/settings', makeUser('ADMIN'));
    const zone = await screen.findByRole('combobox', { name: /Time zone/ });
    expect(zone).toHaveTextContent('Asia/Kolkata');
    await user.click(zone);
    await user.type(screen.getByRole('searchbox', { name: 'Search time zones' }), 'dubai');
    const listbox = screen.getByRole('listbox');
    expect(within(listbox).getAllByRole('option')).toHaveLength(1);
    await user.keyboard('{Enter}');
    expect(zone).toHaveTextContent('Asia/Dubai');
    expect(screen.getByText(/Changing the zone affects only attendance recorded after you save/)).toBeInTheDocument();

    const window = screen.getByRole('spinbutton', { name: /Correction window/ });
    await user.clear(window);
    await user.type(window, '120');
    await user.click(screen.getByRole('button', { name: 'Save settings' }));
    expect(await screen.findByText('Enter 1 to 90 days.')).toBeInTheDocument();
    expect(puts).toHaveLength(0);

    await user.clear(window);
    await user.type(window, '45');
    await user.click(screen.getByRole('button', { name: 'Save settings' }));
    expect(await screen.findByText(/Someone else saved the settings/)).toBeInTheDocument();
    expect(puts[0]).toEqual({ ...settings, timezone: 'Asia/Dubai', correctionWindowDays: 45, version: 7 });

    reply = () => HttpResponse.json({ ...settings, timezone: 'Asia/Dubai', correctionWindowDays: 45, version: 8 });
    await user.click(screen.getByRole('button', { name: 'Save settings' }));
    expect(await screen.findByText('Settings saved')).toBeInTheDocument();
  });

  it('[REQ-UI-06] shows an error with retry', async () => {
    let fail = true;
    server.use(http.get('/api/settings', () => (fail ? problem(500, 'INTERNAL', 'Settings are unavailable.') : HttpResponse.json(settings))));
    const user = userEvent.setup();
    renderApp('/admin/settings', makeUser('ADMIN'));
    expect(await screen.findByText('Settings are unavailable.', {}, { timeout: 3000 })).toBeInTheDocument();
    fail = false;
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByRole('textbox', { name: /Organisation name/ })).toHaveValue('Acme Analytics');
  });
});

describe('work schedules', () => {
  it('[REQ-EMP-07] validates and creates a schedule with chosen working days', async () => {
    const posts: unknown[] = [];
    server.use(
      http.get('/api/work-schedules', () => HttpResponse.json([{ id: 1, name: 'General shift', startTime: '09:30:00', endTime: '18:30:00', graceMinutes: 15, halfDayMinutes: 240, fullDayMinutes: 480, workingDays: ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY'], isDefault: true, version: 3 }])),
      http.post('/api/work-schedules', async ({ request }) => {
        posts.push(await request.json());
        return problem(409, 'DUPLICATE', 'A work schedule with this name already exists.');
      }),
    );
    const user = userEvent.setup();
    renderApp('/admin/schedules', makeUser('ADMIN'));
    expect(await screen.findByText('09:30–18:30')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'New schedule' }));
    const dialog = await screen.findByRole('dialog', { name: 'New work schedule' });
    await user.type(within(dialog).getByRole('textbox', { name: /Name/ }), 'General shift');
    await user.clear(within(dialog).getByLabelText(/End time/));
    await user.type(within(dialog).getByLabelText(/End time/), '08:00');
    await user.click(within(dialog).getByRole('button', { name: 'Create schedule' }));
    expect(await within(dialog).findByText('The end time must be after the start time.')).toBeInTheDocument();

    await user.clear(within(dialog).getByLabelText(/End time/));
    await user.type(within(dialog).getByLabelText(/End time/), '18:30');
    await user.click(within(dialog).getByRole('button', { name: 'Saturday' }));
    await user.click(within(dialog).getByRole('button', { name: 'Create schedule' }));
    expect(await within(dialog).findByText('A work schedule with this name already exists.')).toBeInTheDocument();
    expect(posts[0]).toMatchObject({ name: 'General shift', startTime: '09:30', endTime: '18:30', workingDays: ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY'], isDefault: false });
  });

  it('[REQ-EMP-07] does not let the default schedule be unset', async () => {
    server.use(http.get('/api/work-schedules', () => HttpResponse.json([{ id: 1, name: 'General shift', startTime: '09:30:00', endTime: '18:30:00', graceMinutes: 15, halfDayMinutes: 240, fullDayMinutes: 480, workingDays: ['MONDAY'], isDefault: true, version: 3 }])));
    const user = userEvent.setup();
    renderApp('/admin/schedules', makeUser('ADMIN'));
    await user.click(await screen.findByRole('button', { name: 'Edit General shift' }));
    const toggle = within(await screen.findByRole('dialog')).getByRole('switch', { name: 'Default schedule' });
    expect(toggle).toBeChecked();
    expect(toggle).toBeDisabled();
  });
});

describe('audit log', () => {
  it('[REQ-AUD-01] renders a readable before/after diff with changed fields first', () => {
    render(<AuditDiff before={{ name: 'Acme', correctionWindowDays: 15, recalcOnHolidayChange: true, roles: ['EMPLOYEE'] }} after={{ name: 'Acme', correctionWindowDays: 30, recalcOnHolidayChange: true, roles: ['EMPLOYEE', 'MANAGER'] }} />);
    const rows = screen.getAllByRole('row').slice(1);
    expect(rows.map((row) => row.textContent)).toEqual([
      'Correction window days (changed)1530',
      'Roles (changed)EMPLOYEEEMPLOYEE, MANAGER',
      'NameAcmeAcme',
      'Recalc on holiday changeYesYes',
    ]);
    expect(humanise('LEAVE_APPROVED')).toBe('Leave approved');
  });

  it('[REQ-AUD-01] shows a created record as values and an empty event as a note', () => {
    const { unmount } = render(<AuditDiff before={null} after={{ workDate: '2026-11-05', checkOut: null }} />);
    expect(screen.getByRole('columnheader', { name: 'Value' })).toBeInTheDocument();
    expect(screen.queryByRole('columnheader', { name: 'Before' })).not.toBeInTheDocument();
    expect(screen.getByText('—')).toBeInTheDocument();
    unmount();
    render(<AuditDiff before={null} after={null} />);
    expect(screen.getByText('No field values were recorded for this event.')).toBeInTheDocument();
  });

  it('[REQ-AUD-02] limits HR to its categories, expands an entry and filters by actor', async () => {
    const requests: URLSearchParams[] = [];
    server.use(
      http.get('/api/audit-logs', ({ request }) => {
        requests.push(new URL(request.url).searchParams);
        return HttpResponse.json(
          page([{ id: 911, actor: { id: 9, label: 'kavya@acme.test' }, action: 'EMPLOYEE_UPDATED', category: 'EMPLOYEE', entityType: 'EMPLOYEE', entityId: '14', summary: 'Updated employee Ravi Kumar', before: { designation: 'Engineer' }, after: { designation: 'Senior Engineer' }, ipAddress: '10.0.0.1', createdAt: '2026-11-26T10:00:00Z' }]),
        );
      }),
    );
    const user = userEvent.setup();
    renderApp('/admin/audit', makeUser('HR'));
    const toggle = await screen.findByRole('button', { name: 'Show changes for Updated employee Ravi Kumar' });
    await user.click(toggle);
    expect(toggle).toHaveAttribute('aria-expanded', 'true');
    expect(screen.getByRole('region', { name: 'Changes' })).toHaveTextContent('Senior Engineer');

    await user.click(screen.getByRole('combobox', { name: 'Category' }));
    const options = (await screen.findAllByRole('option')).map((option) => option.textContent);
    expect(options).toEqual(['All categories', 'Employees', 'Leave', 'Balances', 'Attendance', 'Policies']);
    await user.click(screen.getByRole('option', { name: 'Attendance' }));
    await waitFor(() => expect(requests.at(-1)?.get('category')).toBe('ATTENDANCE'));

    await user.click(screen.getByRole('button', { name: 'kavya@acme.test' }));
    await waitFor(() => expect(requests.at(-1)?.get('actorId')).toBe('9'));
    expect(screen.getByText('Actor: kavya@acme.test')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Remove actor filter' }));
    expect(screen.queryByText('Actor: kavya@acme.test')).not.toBeInTheDocument();
  });

  it('[REQ-AUD-02] is not available to employees', async () => {
    renderApp('/admin/audit', makeUser());
    expect(await screen.findByRole('heading', { name: 'You do not have access to this page' })).toBeInTheDocument();
  });
});
