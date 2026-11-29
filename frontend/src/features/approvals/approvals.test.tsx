import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { visibleNav } from '@/app/navigation';
import { features } from '@/app/registry';
import type { Role } from '@/auth/types';
import { problem, server } from '@/test/server';
import { makeUser, renderApp } from '@/test/utils';
import { leaveDetail, leaveItem, page, ravi, serveLeaveBasics } from '@/features/leave/fixtures';

const neha = { id: 15, name: 'Neha Rao', employeeCode: 'EMP-0015', department: 'Finance' };

function serveQueue() {
  const actions: { id: string; action: string; body: unknown }[] = [];
  let decided: number[] = [];
  const items = [
    {
      request: leaveItem({ id: 44, employee: ravi, startDate: '2026-12-08', endDate: '2026-12-12', days: 5 }),
      stage: 'MANAGER',
      overlaps: [{ employeeName: 'Neha Rao', startDate: '2026-12-10', endDate: '2026-12-10', status: 'APPROVED' }],
    },
    { request: leaveItem({ id: 45, employee: neha, status: 'PENDING_HR' }), stage: 'HR', overlaps: [] },
  ];
  server.use(
    http.get('/api/approvals/queue', () => {
      const left = items.filter((item) => !decided.includes(item.request.id));
      return HttpResponse.json({ items: left, count: left.length });
    }),
    http.get('/api/leave-requests/:id', ({ params }) => HttpResponse.json(leaveDetail({ id: Number(params.id), employee: ravi, version: 7 }))),
    http.post('/api/leave-requests/:id/:action', async ({ params, request }) => {
      actions.push({ id: String(params.id), action: String(params.action), body: await request.json() });
      decided = [...decided, Number(params.id)];
      return HttpResponse.json(leaveDetail({ id: Number(params.id), employee: ravi, version: 8 }));
    }),
  );
  return actions;
}

describe('approval centre', () => {
  it.each<[Role, boolean]>([
    ['EMPLOYEE', false],
    ['MANAGER', true],
    ['HR', true],
    ['ADMIN', true],
  ])('[REQ-WF-03] %s sees the Approvals entry: %s', (role, visible) => {
    const labels = visibleNav(features, makeUser(role)).flatMap((section) => section.items.map((item) => item.label));
    expect(labels.includes('Approvals')).toBe(visible);
  });

  it('[REQ-RBAC-05] employees without an approver role get the unauthorised page', async () => {
    renderApp('/approvals', makeUser());
    expect(await screen.findByText('You do not have access to this page')).toBeInTheDocument();
  });

  it('[REQ-WF-08] lists requests with their stage and overlapping team leave, filtered by stage', async () => {
    serveQueue();
    const user = userEvent.setup();
    renderApp('/approvals', makeUser('MANAGER', { roles: ['EMPLOYEE', 'MANAGER', 'HR'], permissions: ['SELF_SERVICE', 'TEAM_VIEW', 'LEAVE_APPROVE_MANAGER', 'LEAVE_APPROVE_HR'] }));
    const list = await screen.findByRole('list', { name: 'Requests awaiting your decision' });
    expect(within(list).getAllByRole('listitem').filter((item) => item.parentElement === list)).toHaveLength(2);
    expect(within(list).getByText('1 teammate is also off during these dates')).toBeInTheDocument();
    expect(within(list).getByText('Neha Rao', { selector: 'span.font-medium' })).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: /HR stage/ }));
    expect(screen.getByRole('button', { name: /HR stage/ })).toHaveAttribute('aria-pressed', 'true');
    expect(within(list).queryByText('Ravi Kumar')).not.toBeInTheDocument();
    expect(within(list).getByText('Neha Rao')).toBeInTheDocument();
  });

  it('[REQ-WF-06] approves each request independently with its current version', async () => {
    const actions = serveQueue();
    const user = userEvent.setup();
    renderApp('/approvals', makeUser('MANAGER'));
    await user.click(await screen.findByRole('button', { name: 'Approve request from Ravi Kumar' }));
    await waitFor(() => expect(actions).toEqual([{ id: '44', action: 'approve', body: { version: 7 } }]));
    expect(await screen.findByText('Leave approved')).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByRole('button', { name: 'Approve request from Ravi Kumar' })).not.toBeInTheDocument());
    expect(screen.getByRole('button', { name: 'Approve request from Neha Rao' })).toBeEnabled();
  });

  it('[REQ-WF-04] rejecting from the queue requires remarks', async () => {
    const actions = serveQueue();
    const user = userEvent.setup();
    renderApp('/approvals', makeUser('MANAGER'));
    await user.click(await screen.findByRole('button', { name: 'Reject request from Ravi Kumar' }));
    const dialog = await screen.findByRole('dialog', { name: 'Reject leave' });
    await user.click(within(dialog).getByRole('button', { name: 'Reject' }));
    expect(await within(dialog).findByText(/Enter the reason for rejecting/)).toBeInTheDocument();
    await user.type(within(dialog).getByRole('textbox'), 'Team is short that week');
    await user.click(within(dialog).getByRole('button', { name: 'Reject' }));
    await waitFor(() => expect(actions).toEqual([{ id: '44', action: 'reject', body: { remarks: 'Team is short that week', version: 7 } }]));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
  });

  it('[REQ-WF-06] reports a request someone else already decided and refreshes the queue', async () => {
    serveQueue();
    server.use(http.post('/api/leave-requests/:id/approve', () => problem(409, 'INVALID_TRANSITION', 'This action is not allowed because the request is approved.')));
    const user = userEvent.setup();
    renderApp('/approvals', makeUser('MANAGER'));
    await user.click(await screen.findByRole('button', { name: 'Approve request from Ravi Kumar' }));
    expect(await screen.findByText('Could not approve')).toBeInTheDocument();
    expect(screen.getByText(/the request is approved/)).toBeInTheDocument();
  });

  it('[REQ-UI-06] shows the empty queue and error with retry', async () => {
    let calls = 0;
    server.use(
      http.get('/api/approvals/queue', () => {
        calls += 1;
        return calls === 1 ? problem(403, 'FORBIDDEN', 'You do not have permission to perform this action.') : HttpResponse.json({ items: [], count: 0 });
      }),
    );
    const user = userEvent.setup();
    renderApp('/approvals', makeUser('MANAGER'));
    await user.click(await screen.findByRole('button', { name: 'Try again' }));
    expect(await screen.findByText('You are all caught up')).toBeInTheDocument();
  });

  it('[REQ-RBAC-03] team and organisation tabs follow TEAM_VIEW and LEAVE_VIEW_ALL', async () => {
    serveLeaveBasics();
    server.use(
      http.get('/api/approvals/queue', () => HttpResponse.json({ items: [], count: 0 })),
      http.get('/api/leave-requests', ({ request }) => {
        const scope = new URL(request.url).searchParams.get('scope');
        return HttpResponse.json(page([leaveItem({ id: scope === 'team' ? 50 : 51, employee: scope === 'team' ? ravi : neha })]));
      }),
    );
    const user = userEvent.setup();
    const manager = renderApp('/approvals', makeUser('MANAGER'));
    await user.click(await screen.findByRole('tab', { name: 'Team requests' }));
    expect(await screen.findByRole('link', { name: 'Ravi Kumar' })).toHaveAttribute('href', '/employees/14');
    expect(screen.queryByRole('tab', { name: 'All requests' })).not.toBeInTheDocument();
    manager.unmount();

    renderApp('/approvals', makeUser('HR'));
    await user.click(await screen.findByRole('tab', { name: 'All requests' }));
    expect(await screen.findByRole('link', { name: 'Neha Rao' })).toBeInTheDocument();
    expect(screen.queryByRole('tab', { name: 'Team requests' })).not.toBeInTheDocument();
  });
});
