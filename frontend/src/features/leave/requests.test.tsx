import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { problem, server } from '@/test/server';
import { makeUser, renderApp } from '@/test/utils';
import { balances, leaveDetail, leaveItem, page, ravi, serveLeaveBasics } from './fixtures';

describe('my leave', () => {
  it('[REQ-LV-07] shows the balance strip and my requests with filters, sorting and paging', async () => {
    serveLeaveBasics();
    const queries: string[] = [];
    server.use(
      http.get('/api/leave-requests', ({ request }) => {
        const params = new URL(request.url).searchParams;
        queries.push(params.toString());
        return HttpResponse.json(page([leaveItem(), leaveItem({ id: 40, status: 'APPROVED', startDate: '2026-10-05', endDate: '2026-10-05', days: 1 })], { totalItems: 25, totalPages: 2 }));
      }),
    );
    const user = userEvent.setup();
    renderApp('/leave', makeUser());

    const strip = await screen.findByRole('list', { name: 'Leave balances' });
    expect(within(strip).getAllByRole('listitem')).toHaveLength(balances.length);
    expect(within(strip).getByText('9.75')).toBeInTheDocument();
    expect(within(strip).getByText(/no balance needed/)).toBeInTheDocument();

    const table = await screen.findByRole('table', { name: 'My leave requests' });
    expect(within(table).getByText('Awaiting manager')).toBeInTheDocument();
    expect(queries[0]).toBe('scope=mine&page=0&size=20&sort=submittedAt%2Cdesc');

    await user.click(screen.getByRole('combobox', { name: 'Filter by status' }));
    await user.click(await screen.findByRole('option', { name: 'Approved' }));
    await waitFor(() => expect(queries.at(-1)).toContain('status=APPROVED'));

    await user.click(within(table).getByRole('button', { name: /Dates/ }));
    await waitFor(() => expect(queries.at(-1)).toContain('sort=startDate%2Casc'));

    await user.click(screen.getByRole('button', { name: 'Next page' }));
    await waitFor(() => expect(queries.at(-1)).toContain('page=1'));
  });

  it('[REQ-UI-06] shows an empty state with a way to apply', async () => {
    serveLeaveBasics();
    server.use(http.get('/api/leave-requests', () => HttpResponse.json(page([]))));
    renderApp('/leave', makeUser());
    expect(await screen.findByText('No leave requests yet')).toBeInTheDocument();
    expect(screen.getAllByRole('link', { name: 'Apply for leave' }).at(-1)).toHaveAttribute('href', '/leave/apply');
  });

  it('[REQ-LV-13] cancels a pending request only after confirmation, using its latest version', async () => {
    serveLeaveBasics();
    const cancels: unknown[] = [];
    server.use(
      http.get('/api/leave-requests', () => HttpResponse.json(page([leaveItem(), leaveItem({ id: 39, status: 'REJECTED_BY_HR' })]))),
      http.get('/api/leave-requests/41', () => HttpResponse.json(leaveDetail({ version: 5 }))),
      http.post('/api/leave-requests/41/cancel', async ({ request }) => {
        cancels.push(await request.json());
        return HttpResponse.json(leaveDetail({ status: 'CANCELLED', version: 6 }));
      }),
    );
    const user = userEvent.setup();
    renderApp('/leave', makeUser());

    await user.click(await screen.findByRole('button', { name: 'Actions for request 39' }));
    expect(await screen.findByRole('menuitem', { name: 'View details' })).toBeInTheDocument();
    expect(screen.queryByRole('menuitem', { name: 'Cancel request' })).not.toBeInTheDocument();
    await user.keyboard('{Escape}');

    await user.click(screen.getByRole('button', { name: 'Actions for request 41' }));
    await user.click(await screen.findByRole('menuitem', { name: 'Cancel request' }));
    const dialog = await screen.findByRole('alertdialog', { name: 'Cancel this leave request?' });
    await user.click(within(dialog).getByRole('button', { name: 'Keep request' }));
    expect(cancels).toEqual([]);

    await user.click(screen.getByRole('button', { name: 'Actions for request 41' }));
    await user.click(await screen.findByRole('menuitem', { name: 'Cancel request' }));
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Cancel request' }));
    await waitFor(() => expect(cancels).toEqual([{ version: 5 }]));
    expect(await screen.findByText('Leave request cancelled')).toBeInTheDocument();
  });
});

describe('leave request detail', () => {
  it('[REQ-WF-04] shows the request, its approval history and the balance impact', async () => {
    server.use(
      http.get('/api/leave-requests/41', () =>
        HttpResponse.json(
          leaveDetail({
            status: 'APPROVED',
            endDate: '2027-01-12',
            originalEndDate: '2027-01-13',
            days: 2,
            timeline: [
              { action: 'SUBMIT', actingRole: 'EMPLOYEE', actor: { id: 11, name: 'Priya Sharma' }, fromStatus: null, toStatus: 'PENDING_MANAGER', remarks: null, at: '2026-11-20T04:00:00Z' },
              { action: 'APPROVE', actingRole: 'MANAGER', actor: { id: 3, name: 'Meera Iyer' }, fromStatus: 'PENDING_MANAGER', toStatus: 'PENDING_HR', remarks: 'Enjoy the wedding.', at: '2026-11-20T06:00:00Z' },
              { action: 'APPROVE', actingRole: 'ADMIN_AS_HR', actor: { id: 1, name: 'Asha Admin' }, fromStatus: 'PENDING_HR', toStatus: 'APPROVED', remarks: null, at: '2026-11-21T06:00:00Z' },
            ],
          }),
        ),
      ),
    );
    renderApp('/leave/requests/41', makeUser());
    expect(await screen.findByRole('heading', { level: 1, name: /Earned leave/ })).toBeInTheDocument();
    expect(screen.getByText('Submitted by Priya Sharma')).toBeInTheDocument();
    expect(screen.getByText('Approved by Meera Iyer (manager)')).toBeInTheDocument();
    expect(screen.getByText('Approved by Asha Admin (administrator acting as HR)')).toBeInTheDocument();
    expect(screen.getByText('“Enjoy the wedding.”')).toBeInTheDocument();
    expect(screen.getByText('Originally until')).toBeInTheDocument();
    expect(screen.getByText(/2 days were deducted when HR approved/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Approve|Reject|Cancel request/ })).not.toBeInTheDocument();
  });

  it('[REQ-WF-02] shows only the actions the server allows and requires remarks to reject', async () => {
    const posts: { path: string; body: unknown }[] = [];
    let current = leaveDetail({ id: 44, employee: ravi, allowedActions: ['APPROVE', 'REJECT'] });
    server.use(
      http.get('/api/leave-requests/44', () => HttpResponse.json(current)),
      http.post('/api/leave-requests/44/:action', async ({ request, params }) => {
        posts.push({ path: String(params.action), body: await request.json() });
        current = leaveDetail({ id: 44, employee: ravi, status: 'REJECTED_BY_MANAGER', version: 3 });
        return HttpResponse.json(current);
      }),
    );
    const user = userEvent.setup();
    renderApp('/leave/requests/44', makeUser('MANAGER'));
    expect(await screen.findByRole('button', { name: 'Approve' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Cancel request' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Shorten leave' })).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Reject' }));
    const dialog = await screen.findByRole('dialog', { name: 'Reject leave' });
    await user.click(within(dialog).getByRole('button', { name: 'Reject' }));
    expect(await within(dialog).findByText(/Enter the reason for rejecting/)).toBeInTheDocument();
    expect(posts).toEqual([]);

    await user.type(within(dialog).getByRole('textbox', { name: /Reason for rejecting/ }), 'Quarter-end close');
    await user.click(within(dialog).getByRole('button', { name: 'Reject' }));
    await waitFor(() => expect(posts).toEqual([{ path: 'reject', body: { remarks: 'Quarter-end close', version: 2 } }]));
    expect(await screen.findByText('Leave rejected')).toBeInTheDocument();
    expect(await screen.findByText('Rejected by manager')).toBeInTheDocument();
  });

  it('[REQ-WF-06] offers a reload when someone else acted first', async () => {
    let version = 2;
    server.use(
      http.get('/api/leave-requests/44', () => HttpResponse.json(leaveDetail({ id: 44, employee: ravi, version, allowedActions: version === 2 ? ['APPROVE', 'REJECT'] : [] }))),
      http.post('/api/leave-requests/44/approve', () => {
        version = 3;
        return problem(409, 'STALE_VERSION', 'This record was changed by someone else. Reload and try again.');
      }),
    );
    const user = userEvent.setup();
    renderApp('/leave/requests/44', makeUser('MANAGER'));
    await user.click(await screen.findByRole('button', { name: 'Approve' }));
    await user.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Approve' }));

    expect(await screen.findByText(/changed by someone else/)).toBeInTheDocument();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Reload request' }));
    await waitFor(() => expect(screen.queryByRole('button', { name: 'Approve' })).not.toBeInTheDocument());
  });

  it('[REQ-LV-14] lets HR shorten started leave to a date inside the range', async () => {
    const posts: unknown[] = [];
    server.use(
      http.get('/api/leave-requests/44', () =>
        HttpResponse.json(leaveDetail({ id: 44, employee: ravi, status: 'APPROVED', startDate: '2026-11-25', endDate: '2026-12-02', days: 6, allowedActions: ['CURTAIL'] })),
      ),
      http.post('/api/leave-requests/44/curtail', async ({ request }) => {
        posts.push(await request.json());
        return HttpResponse.json(leaveDetail({ id: 44, employee: ravi, status: 'APPROVED', startDate: '2026-11-25', endDate: '2026-11-27', version: 3 }));
      }),
    );
    const user = userEvent.setup();
    renderApp('/leave/requests/44', makeUser('HR'));
    await user.click(await screen.findByRole('button', { name: 'Shorten leave' }));
    const dialog = await screen.findByRole('dialog', { name: 'Shorten leave' });
    const date = within(dialog).getByLabelText(/New end date/);
    expect(date).toHaveAttribute('max', '2026-12-01');
    await user.type(within(dialog).getByRole('textbox', { name: /Reason for shortening/ }), 'Back early');
    await user.click(within(dialog).getByRole('button', { name: 'Shorten leave' }));
    expect(await within(dialog).findByText(/Choose a date from/)).toBeInTheDocument();

    await user.type(date, '2026-11-27');
    await user.click(within(dialog).getByRole('button', { name: 'Shorten leave' }));
    await waitFor(() => expect(posts).toEqual([{ remarks: 'Back early', newEndDate: '2026-11-27', version: 2 }]));
  });

  it('[REQ-RBAC-02] explains when the request belongs to someone the user cannot see', async () => {
    server.use(http.get('/api/leave-requests/50', () => problem(403, 'FORBIDDEN', 'You do not have permission to perform this action.')));
    renderApp('/leave/requests/50', makeUser());
    expect(await screen.findByText('You cannot view this request')).toBeInTheDocument();
  });
});
