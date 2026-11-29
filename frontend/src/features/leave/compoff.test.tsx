import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { delay, http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { visibleNav } from '@/app/navigation';
import { features } from '@/app/registry';
import { problem, server } from '@/test/server';
import { makeUser, renderApp } from '@/test/utils';
import { page } from './fixtures';

const employee = { id: 14, name: 'Ravi Kumar', employeeCode: 'EMP-0014', department: 'Finance' };
const request = (id: number, status: string, extra: object = {}) => ({
  id,
  employee,
  workDate: '2026-11-22',
  days: 1,
  reason: 'Quarter-end close',
  status,
  reviewRemarks: null,
  reviewedAt: null,
  expiresOn: null,
  expired: false,
  createdAt: '2026-11-23T05:00:00Z',
  version: 2,
  ...extra,
});

describe('comp-off', () => {
  it('[REQ-LV-12] requests comp-off once, maps server rule errors, and lists credits with expiry', async () => {
    const posts: unknown[] = [];
    server.use(
      http.get('/api/comp-off/mine', () =>
        HttpResponse.json(page([request(2, 'APPROVED', { expiresOn: '2027-02-20', reviewRemarks: 'Thanks' }), request(1, 'APPROVED', { expired: true })])),
      ),
      http.post('/api/comp-off', async ({ request: incoming }) => {
        posts.push(await incoming.json());
        await delay(30);
        return posts.length === 1
          ? problem(422, 'BUSINESS_RULE', 'Comp-off is earned only for work on a weekend or a holiday.')
          : HttpResponse.json(request(3, 'PENDING'), { status: 201 });
      }),
    );
    const user = userEvent.setup();
    renderApp('/leave/comp-off', makeUser());
    const table = await screen.findByRole('table', { name: 'My comp-off requests' });
    expect(await within(table).findByText('20 Feb 2027')).toBeInTheDocument();
    expect(within(table).getByText('Expired')).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Review queue' })).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Submit request' }));
    expect(await screen.findByText('Enter the date you worked.')).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText(/Date worked/), { target: { value: '2026-11-22' } });
    await user.type(screen.getByRole('textbox', { name: /Reason/ }), 'Quarter-end close');
    await user.dblClick(screen.getByRole('button', { name: 'Submit request' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('only for work on a weekend or a holiday');
    expect(posts).toHaveLength(1);

    await user.click(screen.getByRole('button', { name: 'Submit request' }));
    expect(await screen.findByText('Comp-off requested')).toBeInTheDocument();
    expect(posts[1]).toEqual({ workDate: '2026-11-22', reason: 'Quarter-end close' });
  });

  it('[REQ-UI-05] withdrawing a pending request needs confirmation', async () => {
    const cancels: unknown[] = [];
    server.use(
      http.get('/api/comp-off/mine', () => HttpResponse.json(page([request(4, 'PENDING')]))),
      http.post('/api/comp-off/4/cancel', async ({ request: incoming }) => {
        cancels.push(await incoming.json());
        return HttpResponse.json(request(4, 'CANCELLED'));
      }),
    );
    const user = userEvent.setup();
    renderApp('/leave/comp-off', makeUser());
    await user.click(await screen.findByRole('button', { name: 'Withdraw' }));
    const dialog = await screen.findByRole('alertdialog');
    expect(cancels).toEqual([]);
    await user.click(within(dialog).getByRole('button', { name: 'Withdraw request' }));
    await waitFor(() => expect(cancels).toEqual([{ version: 2 }]));
  });

  it('[REQ-ATT-11] reviewers approve, and must give remarks to reject', async () => {
    const reviews: { action: string; body: unknown }[] = [];
    server.use(
      http.get('/api/comp-off/mine', () => HttpResponse.json(page([]))),
      http.get('/api/comp-off/queue', () => HttpResponse.json(page([request(9, 'PENDING'), request(8, 'PENDING', { employee: { ...employee, id: 15, name: 'Neha Rao' } })]))),
      http.post('/api/comp-off/:id/:action', async ({ params, request: incoming }) => {
        reviews.push({ action: `${String(params.id)}/${String(params.action)}`, body: await incoming.json() });
        return HttpResponse.json(request(Number(params.id), 'APPROVED'));
      }),
    );
    const user = userEvent.setup();
    renderApp('/leave/comp-off', makeUser('HR'));
    await user.click(await screen.findByRole('link', { name: 'Review queue' }));
    await user.click(await screen.findByRole('button', { name: 'Reject comp-off for Ravi Kumar' }));
    const dialog = await screen.findByRole('dialog', { name: 'Reject comp-off' });
    await user.click(within(dialog).getByRole('button', { name: 'Reject' }));
    expect(await within(dialog).findByText(/Enter the reason for rejecting/)).toBeInTheDocument();
    await user.type(within(dialog).getByRole('textbox'), 'No attendance record');
    await user.click(within(dialog).getByRole('button', { name: 'Reject' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());

    await user.click(screen.getByRole('button', { name: 'Approve comp-off for Neha Rao' }));
    await user.click(within(await screen.findByRole('dialog', { name: 'Approve comp-off' })).getByRole('button', { name: 'Approve' }));
    await waitFor(() =>
      expect(reviews).toEqual([
        { action: '9/reject', body: { remarks: 'No attendance record', version: 2 } },
        { action: '8/approve', body: { version: 2 } },
      ]),
    );
  });

  it('[REQ-RBAC-05] the review queue and its nav entry need ATTENDANCE_MANAGE', async () => {
    const labels = (role: 'EMPLOYEE' | 'HR') => visibleNav(features, makeUser(role)).flatMap((section) => section.items.map((item) => item.label));
    expect(labels('EMPLOYEE')).not.toContain('Comp-off review');
    expect(labels('HR')).toContain('Comp-off review');
    renderApp('/leave/comp-off/review', makeUser());
    expect(await screen.findByText('You do not have access to this page')).toBeInTheDocument();
  });

  it('[REQ-NOT-01] notification links to /attendance/comp-off open the right tab', async () => {
    server.use(http.get('/api/comp-off/queue', () => HttpResponse.json(page([]))), http.get('/api/comp-off/mine', () => HttpResponse.json(page([]))));
    const { router } = renderApp('/attendance/comp-off', makeUser('HR'));
    await waitFor(() => expect(router.state.location.pathname).toBe('/leave/comp-off/review'));
    expect(await screen.findByText('Nothing to review')).toBeInTheDocument();
  });
});
