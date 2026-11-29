import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { ClipboardCheck, FileText, House, Settings, Users } from 'lucide-react';
import { http, HttpResponse } from 'msw';
import { createMemoryRouter, Outlet } from 'react-router';
import { RouterProvider } from 'react-router/dom';
import { describe, expect, it } from 'vitest';
import { AuthProvider, usePermission } from '@/auth/AuthProvider';
import type { Role } from '@/auth/types';
import { createQueryClient } from '@/lib/query';
import { server } from '@/test/server';
import { makeUser, renderApp, signInAs } from '@/test/utils';
import { requirePermission } from './guards';
import { AppErrorPage } from './pages';
import { visibleNav, visibleShortcuts } from './navigation';
import { Providers } from './Providers';
import { CommandPalette } from './shell/CommandPalette';
import { NavList } from './shell/Sidebar';
import type { Feature } from './types';

/** Representative features with the permissions later page workers will use. */
const sampleFeatures: Feature[] = [
  { id: 'home', routes: [], nav: [{ label: 'Home', to: '/', icon: House, group: 'Workspace', order: 0, end: true }] },
  {
    id: 'team',
    routes: [],
    nav: [{ label: 'Team leave', to: '/team', icon: Users, group: 'Team', order: 0, permission: 'TEAM_VIEW' }],
  },
  {
    id: 'approvals',
    routes: [],
    nav: [
      { label: 'HR approvals', to: '/approvals/hr', icon: ClipboardCheck, group: 'Organisation', order: 1, permission: 'LEAVE_APPROVE_HR' },
      { label: 'Reports', to: '/reports', icon: FileText, group: 'Organisation', order: 0, permission: ['REPORT_TEAM', 'REPORT_ORG'] },
    ],
  },
  {
    id: 'admin',
    routes: [],
    nav: [{ label: 'Settings', to: '/admin/settings', icon: Settings, group: 'Administration', order: 0, permission: 'SETTINGS_MANAGE' }],
    shortcuts: [{ label: 'Role assignments', to: '/admin/roles', icon: Settings, permission: 'ROLE_ASSIGN' }],
  },
];

const labelsFor = (role: Role) =>
  visibleNav(sampleFeatures, makeUser(role)).map((section) => [section.group, section.items.map((item) => item.label)]);

describe('role-based navigation', () => {
  it.each<[Role, unknown]>([
    ['EMPLOYEE', [['Workspace', ['Home']]]],
    ['MANAGER', [['Workspace', ['Home']], ['Team', ['Team leave']], ['Organisation', ['Reports']]]],
    ['HR', [['Workspace', ['Home']], ['Organisation', ['Reports', 'HR approvals']]]],
    ['ADMIN', [['Workspace', ['Home']], ['Organisation', ['Reports']], ['Administration', ['Settings']]]],
  ])('[REQ-UI-02] %s sees only the entries their permissions allow', (role, expected) => {
    expect(labelsFor(role)).toEqual(expected);
  });

  it('[REQ-UI-02] renders grouped navigation with the current page marked', () => {
    const router = createMemoryRouter(
      [{ path: '*', element: <NavList sections={visibleNav(sampleFeatures, makeUser('MANAGER'))} /> }],
      { initialEntries: ['/team'] },
    );
    render(<RouterProvider router={router} />);
    const nav = screen.getByRole('navigation', { name: 'Main' });
    expect(within(nav).getByRole('list', { name: 'Team' })).toBeInTheDocument();
    expect(within(nav).getByRole('link', { name: 'Team leave' })).toHaveAttribute('aria-current', 'page');
    expect(within(nav).getByRole('link', { name: 'Home' })).not.toHaveAttribute('aria-current');
    expect(within(nav).queryByRole('link', { name: 'Settings' })).not.toBeInTheDocument();
  });

  it('[REQ-UI-02] the real shell shows the registered entries and remembers a collapsed sidebar', async () => {
    const user = userEvent.setup();
    const first = renderApp('/', makeUser());
    const [nav] = await screen.findAllByRole('navigation', { name: 'Main' });
    if (!nav) throw new Error('navigation missing');
    expect(within(nav).getByRole('link', { name: 'Home' })).toHaveAttribute('aria-current', 'page');
    expect(within(nav).getByRole('link', { name: 'Notifications' })).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Collapse sidebar' }));
    expect(window.localStorage.getItem('leavedesk.sidebar')).toBe('collapsed');
    first.unmount();

    renderApp('/', makeUser());
    expect(await screen.findByRole('button', { name: 'Expand sidebar' })).toHaveAttribute('aria-expanded', 'false');
  });

  it('[REQ-UI-07] opens the navigation drawer on small screens and closes it after navigating', async () => {
    const user = userEvent.setup();
    const { router } = renderApp('/', makeUser());
    await user.click(await screen.findByRole('button', { name: 'Open navigation' }));
    const drawer = await screen.findByRole('dialog', { name: 'Navigation' });
    await user.click(within(drawer).getByRole('link', { name: 'Notifications' }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/notifications'));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
  });
});

describe('route guards and status pages', () => {
  function renderGuarded(role: Role) {
    signInAs(makeUser(role));
    const router = createMemoryRouter(
      [
        {
          element: (
            <AuthProvider>
              <Outlet />
            </AuthProvider>
          ),
          children: [requirePermission('LEAVE_APPROVE_HR', [{ path: '/approvals/hr', element: <h1>HR approval queue</h1> }])],
        },
      ],
      { initialEntries: ['/approvals/hr'] },
    );
    render(
      <Providers client={createQueryClient()}>
        <RouterProvider router={router} />
      </Providers>,
    );
  }

  it.each<Role>(['EMPLOYEE', 'MANAGER', 'ADMIN'])('[REQ-UI-09] %s gets the Unauthorized page for an HR route', async (role) => {
    renderGuarded(role);
    expect(await screen.findByRole('heading', { name: 'You do not have access to this page' })).toBeInTheDocument();
    expect(screen.queryByText('HR approval queue')).not.toBeInTheDocument();
  });

  it('[REQ-RBAC-05] usePermission reflects the signed-in role', async () => {
    function Probe() {
      const canApprove = usePermission('LEAVE_APPROVE_HR');
      const canReport = usePermission(['REPORT_TEAM', 'REPORT_ORG']);
      return <p>{`approve:${String(canApprove)} report:${String(canReport)}`}</p>;
    }
    signInAs(makeUser('MANAGER'));
    const router = createMemoryRouter([{ path: '/', element: <AuthProvider><Probe /></AuthProvider> }]);
    renderWithProviders(router);
    expect(await screen.findByText('approve:false report:true')).toBeInTheDocument();
  });

  it('[REQ-UI-09] HR can open the HR route', async () => {
    renderGuarded('HR');
    expect(await screen.findByRole('heading', { name: 'HR approval queue' })).toBeInTheDocument();
  });

  it('[REQ-UI-09] unknown addresses show the not-found page inside the shell', async () => {
    renderApp('/no/such/page', makeUser());
    expect(await screen.findByRole('heading', { name: 'Page not found' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Go to home' })).toHaveAttribute('href', '/');
    expect(screen.getAllByRole('navigation', { name: 'Main' }).length).toBeGreaterThan(0);
  });

  it('[REQ-UI-09] shows the application error page when /me fails and recovers on retry', async () => {
    let fail = true;
    server.use(
      http.get('/api/auth/me', () =>
        fail ? HttpResponse.json({ code: 'INTERNAL', detail: 'Something went wrong on our side.' }, { status: 500 }) : HttpResponse.json(makeUser()),
      ),
    );
    renderApp('/');
    expect(await screen.findByText('LeaveDesk could not start', {}, { timeout: 4000 })).toBeInTheDocument();
    fail = false;
    await userEvent.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByRole('heading', { name: 'Good morning, Priya' })).toBeInTheDocument();
  });

  it('[REQ-UI-09] a crashing page renders the application error page', async () => {
    function Broken(): never {
      throw new Error('boom');
    }
    const router = createMemoryRouter([{ path: '/', element: <Broken />, errorElement: <AppErrorPage /> }]);
    render(<RouterProvider router={router} />);
    expect(await screen.findByRole('heading', { name: 'Something went wrong' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Reload page' })).toBeInTheDocument();
  });
});

describe('command palette', () => {
  function searchHandler(log: string[]) {
    return http.get('/api/search', ({ request }) => {
      const q = new URL(request.url).searchParams.get('q') ?? '';
      log.push(q);
      return HttpResponse.json({
        employees: [{ id: 5, name: 'Neha Rao', employeeCode: 'EMP-0005', designation: 'HR Partner', department: 'People' }],
        departments: [{ id: 3, name: 'Network Operations', code: 'NOC' }],
      });
    });
  }

  it('[REQ-UI-03] opens with Ctrl+K, debounces the search and opens the chosen result with the keyboard', async () => {
    const log: string[] = [];
    server.use(searchHandler(log));
    const user = userEvent.setup();
    const { router } = renderApp('/', makeUser());
    await screen.findByRole('heading', { name: 'Good morning, Priya' });

    await user.keyboard('{Control>}k{/Control}');
    const input = await screen.findByRole('combobox', { name: 'Search pages, people and departments' });
    await user.type(input, 'n');
    expect(screen.getByText('Type at least 2 characters to search people and departments.')).toBeInTheDocument();
    await user.type(input, 'eh');

    expect(await screen.findByRole('option', { name: /Neha Rao/ })).toBeInTheDocument();
    expect(log).toEqual(['neh']);
    expect(screen.getByRole('option', { name: /Network Operations/ })).toBeInTheDocument();

    const selected = () => screen.getAllByRole('option').find((option) => option.getAttribute('aria-selected') === 'true');
    expect(selected()).toHaveTextContent('Neha Rao');
    expect(input).toHaveAttribute('aria-activedescendant', selected()?.id);
    await user.keyboard('{ArrowDown}');
    expect(selected()).toHaveTextContent('Network Operations');
    await user.keyboard('{ArrowUp}{Enter}');

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    await waitFor(() => expect(router.state.location.pathname).toBe('/employees/5'));
  });

  it('[REQ-UI-03] [REQ-UI-08] names the search button by its visible text and returns focus to it on close', async () => {
    const user = userEvent.setup();
    renderApp('/', makeUser());
    await screen.findByRole('heading', { level: 1 });
    const button = screen.getByRole('button', { name: /^Search…\s?Ctrl K$/ });
    expect(button).not.toHaveAttribute('aria-label');

    await user.click(button);
    expect(await screen.findByRole('combobox', { name: 'Search pages, people and departments' })).toHaveFocus();
    await user.keyboard('{Escape}');
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(button).toHaveFocus();
  });

  it('[REQ-UI-03] shows page shortcuts filtered by permission and by the typed text', async () => {
    const user = userEvent.setup();
    const openFor = (role: Role) => {
      const router = createMemoryRouter(
        [{ path: '*', element: <CommandPalette open onOpenChange={() => undefined} shortcuts={visibleShortcuts(sampleFeatures, makeUser(role))} /> }],
      );
      return renderWithProviders(router);
    };

    const employee = openFor('EMPLOYEE');
    expect(screen.getAllByRole('option').map((o) => o.textContent)).toEqual(['Home']);
    employee.unmount();

    openFor('ADMIN');
    expect(screen.getAllByRole('option').map((o) => o.textContent)).toEqual(['Home', 'Reports', 'Settings', 'Role assignments']);
    await user.type(screen.getByRole('combobox'), 'rol');
    expect(screen.getAllByRole('option').map((o) => o.textContent)).toEqual(['Role assignments']);
  });
});

function renderWithProviders(router: ReturnType<typeof createMemoryRouter>) {
  return render(
    <Providers client={createQueryClient()}>
      <RouterProvider router={router} />
    </Providers>,
  );
}

describe('notification popover', () => {
  it('[REQ-UI-04] shows the unread count, lists notifications and marks all as read', async () => {
    let unread = 3;
    let markedAll = false;
    server.use(
      http.get('/api/notifications/unread-count', () => HttpResponse.json({ count: unread })),
      http.get('/api/notifications', ({ request }) => {
        expect(new URL(request.url).searchParams.get('size')).toBe('8');
        return HttpResponse.json({
          items: [
            { id: 1, type: 'LEAVE_APPROVED', title: 'Leave approved', body: 'Your casual leave for 4 Dec was approved.', link: '/leave/41', read: false, createdAt: new Date().toISOString() },
            { id: 2, type: 'HOLIDAY', title: 'Upcoming holiday', body: 'Office closed on 25 Dec.', link: null, read: true, createdAt: new Date().toISOString() },
          ],
          page: 0,
          size: 8,
          totalItems: 2,
          totalPages: 1,
        });
      }),
      http.post('/api/notifications/read-all', () => {
        markedAll = true;
        unread = 0;
        return new HttpResponse(null, { status: 204 });
      }),
    );
    const user = userEvent.setup();
    renderApp('/', makeUser());
    const bell = await screen.findByRole('button', { name: 'Notifications, 3 unread' });
    expect(within(bell).getByText('3')).toHaveAttribute('aria-hidden', 'true');

    await user.click(bell);
    const panel = await screen.findByRole('dialog', { name: 'Notifications' });
    expect(await within(panel).findByText('Leave approved')).toBeInTheDocument();
    expect(within(panel).getByText('Unread:')).toBeInTheDocument();

    await user.click(within(panel).getByRole('button', { name: 'Mark all as read' }));
    expect(await screen.findByRole('button', { name: 'Notifications' })).toBeInTheDocument();
    expect(markedAll).toBe(true);
  });

  it('[REQ-UI-04] opening a notification marks it read and follows its link', async () => {
    let read: string | undefined;
    server.use(
      http.get('/api/notifications/unread-count', () => HttpResponse.json({ count: 1 })),
      http.get('/api/notifications', () =>
        HttpResponse.json({
          items: [{ id: 9, type: 'LEAVE_SUBMITTED', title: 'New leave request', body: 'Ravi requested 2 days.', link: '/approvals', read: false, createdAt: new Date().toISOString() }],
          page: 0,
          size: 8,
          totalItems: 1,
          totalPages: 1,
        }),
      ),
      http.post('/api/notifications/:id/read', ({ params }) => {
        read = String(params.id);
        return new HttpResponse(null, { status: 204 });
      }),
    );
    const user = userEvent.setup();
    const { router } = renderApp('/', makeUser());
    await user.click(await screen.findByRole('button', { name: 'Notifications, 1 unread' }));
    await user.click(await screen.findByRole('button', { name: /New leave request/ }));
    await waitFor(() => expect(read).toBe('9'));
    // /approvals is a lazy route, so the navigation commits once its module has loaded.
    await waitFor(() => expect(router.state.location.pathname).toBe('/approvals'));
  });
});
