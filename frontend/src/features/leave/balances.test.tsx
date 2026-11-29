import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { problem, server } from '@/test/server';
import { makeUser, renderApp } from '@/test/utils';
import { balances, page, serveLeaveBasics } from './fixtures';

const ravi = { id: 14, employeeCode: 'EMP-0014', name: 'Ravi Kumar', designation: 'Analyst', department: { id: 2, name: 'Finance' } };

describe('leave balances', () => {
  it('[REQ-LV-07] explains every ledger entry in plain English', async () => {
    serveLeaveBasics();
    server.use(
      http.get('/api/leave-balances/103/ledger', () =>
        HttpResponse.json([
          { id: 1, entryType: 'CARRY_FORWARD', amount: 6, requestId: null, actor: null, note: null, createdAt: '2026-01-01T00:05:00Z' },
          { id: 2, entryType: 'RESERVE', amount: 3, requestId: 41, actor: { id: 11, name: 'Priya Sharma' }, note: null, createdAt: '2026-11-02T09:00:00Z' },
          { id: 3, entryType: 'ADJUSTMENT', amount: -1, requestId: null, actor: { id: 5, name: 'Kabir Singh' }, note: 'Correction', createdAt: '2026-11-03T09:00:00Z' },
        ]),
      ),
    );
    const user = userEvent.setup();
    renderApp('/leave/balances', makeUser());
    const table = await screen.findByRole('table', { name: /Leave balances for/ });
    expect(await within(table).findByText('Not tracked')).toBeInTheDocument();
    expect(screen.queryByRole('combobox', { name: 'Employee' })).not.toBeInTheDocument();

    await user.click(within(table).getByRole('button', { name: 'View ledger for Earned leave' }));
    const drawer = await screen.findByRole('dialog', { name: /Earned leave/ });
    expect(await within(drawer).findByText('Carried forward')).toBeInTheDocument();
    expect(within(drawer).getByText(/Unused days brought over from last year/)).toBeInTheDocument();
    expect(within(drawer).getByText('Reserved for a request')).toBeInTheDocument();
    expect(within(drawer).getByText('−3')).toBeInTheDocument();
    expect(within(drawer).getByText('−1')).toBeInTheDocument();
    expect(within(drawer).getByText('“Correction”')).toBeInTheDocument();
    expect(within(drawer).getByRole('link', { name: 'View request' })).toHaveAttribute('href', '/leave/requests/41');
  });

  it('[REQ-LV-10] HR picks an employee and adjusts their balance with a required reason', async () => {
    serveLeaveBasics();
    const requested: string[] = [];
    const adjustments: unknown[] = [];
    server.use(
      http.get('/api/employees', () => HttpResponse.json(page([ravi]))),
      http.get('/api/leave-balances', ({ request }) => {
        requested.push(new URL(request.url).searchParams.toString());
        return HttpResponse.json(balances);
      }),
      http.post('/api/leave-balances/adjustments', async ({ request }) => {
        adjustments.push(await request.json());
        return HttpResponse.json(balances[0], { status: 201 });
      }),
    );
    const user = userEvent.setup();
    renderApp('/leave/balances', makeUser('HR'));
    expect(screen.queryByRole('button', { name: 'Adjust balance' })).not.toBeInTheDocument();

    await user.click(await screen.findByRole('combobox', { name: 'Employee' }));
    await user.keyboard('Ravi');
    await user.click(await screen.findByRole('option', { name: /Ravi Kumar/ }));
    await waitFor(() => expect(requested.at(-1)).toMatch(/^employeeId=14&year=\d{4}$/));

    await user.click(await screen.findByRole('button', { name: 'Adjust balance' }));
    const dialog = await screen.findByRole('dialog', { name: 'Adjust balance' });
    await user.click(within(dialog).getByRole('button', { name: 'Save adjustment' }));
    expect(await within(dialog).findByText('Choose a leave type.')).toBeInTheDocument();
    expect(within(dialog).getByText('Enter the number of days.')).toBeInTheDocument();
    expect(within(dialog).getByText('The reason must be 3 to 300 characters.')).toBeInTheDocument();
    expect(within(dialog).queryByRole('option', { name: /Unpaid/ })).not.toBeInTheDocument();

    await user.click(within(dialog).getByRole('combobox', { name: /Leave type/ }));
    await user.click(await screen.findByRole('option', { name: /Casual leave/ }));
    await user.type(within(dialog).getByRole('textbox', { name: /Days/ }), '0');
    await user.type(within(dialog).getByRole('textbox', { name: /Reason/ }), 'Worked the audit week');
    await user.click(within(dialog).getByRole('button', { name: 'Save adjustment' }));
    expect(await within(dialog).findByText('The adjustment cannot be zero.')).toBeInTheDocument();

    await user.clear(within(dialog).getByRole('textbox', { name: /Days/ }));
    await user.type(within(dialog).getByRole('textbox', { name: /Days/ }), '-1.5');
    await user.click(within(dialog).getByRole('button', { name: 'Save adjustment' }));
    await waitFor(() => expect(adjustments).toEqual([{ employeeId: 14, leaveTypeId: 1, year: new Date().getFullYear(), amount: -1.5, note: 'Worked the audit week' }]));
    expect(await screen.findByText('Balance adjusted')).toBeInTheDocument();
  });

  it('[REQ-RBAC-04] shows the server refusal when HR adjusts their own balance', async () => {
    serveLeaveBasics();
    server.use(
      http.get('/api/employees', () => HttpResponse.json(page([ravi]))),
      http.get('/api/leave-balances', () => HttpResponse.json(balances)),
      http.post('/api/leave-balances/adjustments', () => problem(403, 'SELF_APPROVAL', 'You cannot adjust your own balance.')),
    );
    const user = userEvent.setup();
    renderApp('/leave/balances', makeUser('HR'));
    await user.click(await screen.findByRole('combobox', { name: 'Employee' }));
    await user.click(await screen.findByRole('option', { name: /Ravi Kumar/ }));
    await user.click(await screen.findByRole('button', { name: 'Adjust balance' }));
    const dialog = await screen.findByRole('dialog', { name: 'Adjust balance' });
    await user.click(within(dialog).getByRole('combobox', { name: /Leave type/ }));
    await user.click(await screen.findByRole('option', { name: /Casual leave/ }));
    await user.type(within(dialog).getByRole('textbox', { name: /Days/ }), '1');
    await user.type(within(dialog).getByRole('textbox', { name: /Reason/ }), 'Bonus day');
    await user.click(within(dialog).getByRole('button', { name: 'Save adjustment' }));
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('You cannot adjust your own balance.');
  });
});
