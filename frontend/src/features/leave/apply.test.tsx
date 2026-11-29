import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent, { type UserEvent } from '@testing-library/user-event';
import { delay, http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { problem, server } from '@/test/server';
import { makeUser, renderApp } from '@/test/utils';
import { leaveDetail, quote, serveLeaveBasics } from './fixtures';

async function chooseType(user: UserEvent, name: RegExp) {
  await user.click(await screen.findByRole('combobox', { name: /Leave type/ }));
  await user.click(await screen.findByRole('option', { name }));
}

function setDates(start: string, end: string) {
  fireEvent.change(screen.getByLabelText(/Start date/), { target: { value: start } });
  fireEvent.change(screen.getByLabelText(/End date/), { target: { value: end } });
}

function serveQuote(body = quote) {
  const quotes: unknown[] = [];
  server.use(
    http.post('/api/leave-requests/quote', async ({ request }) => {
      quotes.push(await request.json());
      return HttpResponse.json(body);
    }),
  );
  return quotes;
}

describe('apply for leave', () => {
  it('[REQ-LV-04] shows the live quote: days, excluded dates with names, available and projected balance', async () => {
    serveLeaveBasics();
    const quotes = serveQuote();
    const user = userEvent.setup();
    renderApp('/leave/apply', makeUser());

    expect(await screen.findByText(/Choose a leave type and dates/)).toBeInTheDocument();
    await chooseType(user, /Earned leave/);
    setDates('2026-12-21', '2026-12-26');

    const summary = (await screen.findByRole('heading', { name: 'Summary' })).closest('section') as HTMLElement;
    expect(await within(summary).findByText('3 days')).toBeInTheDocument();
    expect(within(summary).getByText('Christmas (holiday)')).toBeInTheDocument();
    expect(within(summary).getByText('Weekend')).toBeInTheDocument();
    expect(within(summary).getByText('9.75 days')).toBeInTheDocument();
    expect(within(summary).getByText('6.75 days')).toBeInTheDocument();
    expect(within(summary).getByText(/Ready to submit/)).toBeInTheDocument();
    expect(quotes.at(-1)).toEqual({ leaveTypeId: 3, startDate: '2026-12-21', endDate: '2026-12-26', session: 'FULL_DAY' });
  });

  it('[REQ-LV-05] [REQ-LV-06] lists every problem from the quote and blocks submission', async () => {
    serveLeaveBasics();
    serveQuote({
      ...quote,
      valid: false,
      projected: -1.25,
      problems: [
        { code: 'INSUFFICIENT_BALANCE', message: 'You have 1.75 days of Earned leave available; this request needs 3.' },
        { code: 'LEAVE_OVERLAP', message: 'These dates overlap another leave request that is pending or approved.' },
      ],
    });
    const user = userEvent.setup();
    renderApp('/leave/apply', makeUser());
    await chooseType(user, /Earned leave/);
    setDates('2026-12-21', '2026-12-26');

    expect(await screen.findByText(/this request needs 3/)).toBeInTheDocument();
    expect(screen.getByText(/overlap another leave request/)).toBeInTheDocument();
    expect(screen.getByText('Resolve the problems shown to submit.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Submit request' })).toBeDisabled();
  });

  it('[REQ-UI-05] shows validation messages before anything is sent', async () => {
    serveLeaveBasics();
    const user = userEvent.setup();
    renderApp('/leave/apply', makeUser());
    await user.click(await screen.findByRole('button', { name: 'Submit request' }));
    expect(await screen.findByText('Choose a leave type.')).toBeInTheDocument();
    expect(screen.getByText('Enter a start date.')).toBeInTheDocument();
    expect(screen.getByText('Enter an end date.')).toBeInTheDocument();
    expect(screen.getByText('The reason must be 3 to 1000 characters.')).toBeInTheDocument();
  });

  it('[REQ-LV-03] offers half days only for single-day requests of types that allow them', async () => {
    serveLeaveBasics();
    const quotes = serveQuote({ ...quote, days: 0.5, workingDates: ['2026-12-21'], excludedDates: [] });
    const user = userEvent.setup();
    renderApp('/leave/apply', makeUser());
    await chooseType(user, /Casual leave/);
    setDates('2026-12-21', '2026-12-22');
    expect(screen.queryByRole('radio', { name: /First half/ })).not.toBeInTheDocument();

    setDates('2026-12-21', '2026-12-21');
    await user.click(await screen.findByRole('radio', { name: /First half/ }));
    await waitFor(() => expect(quotes.at(-1)).toMatchObject({ session: 'FIRST_HALF' }));
    expect(await screen.findByText('0.5 days')).toBeInTheDocument();

    await chooseType(user, /Earned leave/);
    expect(screen.queryByRole('radio', { name: /First half/ })).not.toBeInTheDocument();
  });

  it('[REQ-LV-05] submits once, then opens the new request with a confirmation', async () => {
    serveLeaveBasics();
    serveQuote();
    const posts: unknown[] = [];
    server.use(
      http.post('/api/leave-requests', async ({ request }) => {
        posts.push(await request.json());
        await delay(50);
        return HttpResponse.json(leaveDetail({ id: 77, startDate: '2026-12-21', endDate: '2026-12-26' }), { status: 201 });
      }),
      http.get('/api/leave-requests/77', () => HttpResponse.json(leaveDetail({ id: 77, startDate: '2026-12-21', endDate: '2026-12-26' }))),
    );
    const user = userEvent.setup();
    const { router } = renderApp('/leave/apply', makeUser());
    await chooseType(user, /Earned leave/);
    setDates('2026-12-21', '2026-12-26');
    await user.type(screen.getByRole('textbox', { name: /Reason/ }), 'Year-end trip');
    expect(await screen.findByText(/Ready to submit/)).toBeInTheDocument();

    const submit = screen.getByRole('button', { name: 'Submit request' });
    await user.dblClick(submit);
    await waitFor(() => expect(router.state.location.pathname).toBe('/leave/requests/77'));
    expect(posts).toEqual([{ leaveTypeId: 3, startDate: '2026-12-21', endDate: '2026-12-26', session: 'FULL_DAY', reason: 'Year-end trip' }]);
    expect(await screen.findByText('Leave request submitted')).toBeInTheDocument();
  });

  it('[REQ-UI-05] puts server field errors on their fields and shows rule errors above the form', async () => {
    serveLeaveBasics();
    serveQuote();
    let attempt = 0;
    server.use(
      http.post('/api/leave-requests', () => {
        attempt += 1;
        return attempt === 1
          ? problem(400, 'VALIDATION_FAILED', 'The request contains invalid fields.', {
              errors: { reason: 'The reason must be 3 to 1000 characters.', rangeOrdered: 'The end date cannot be before the start date.' },
            })
          : problem(422, 'NO_MANAGER', 'You have no reporting manager. Ask HR to assign one.');
      }),
    );
    const user = userEvent.setup();
    renderApp('/leave/apply', makeUser());
    await chooseType(user, /Earned leave/);
    setDates('2026-12-21', '2026-12-26');
    await user.type(screen.getByRole('textbox', { name: /Reason/ }), 'Trip');
    await screen.findByText(/Ready to submit/);
    await user.click(screen.getByRole('button', { name: 'Submit request' }));

    expect(await screen.findByText('The end date cannot be before the start date.')).toBeInTheDocument();
    expect(screen.getByRole('textbox', { name: /Reason/ })).toHaveAccessibleDescription(/The reason must be 3 to 1000 characters/);

    await user.click(screen.getByRole('button', { name: 'Submit request' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('You have no reporting manager');
  });

  it('[REQ-UI-06] shows an error with retry when leave types cannot be loaded', async () => {
    let calls = 0;
    server.use(
      http.get('/api/leave-types', () => {
        calls += 1;
        return calls <= 2 ? problem(503, 'INTERNAL', 'The service is unavailable.') : HttpResponse.json([]);
      }),
      http.get('/api/leave-balances/me', () => HttpResponse.json([])),
    );
    const user = userEvent.setup();
    renderApp('/leave/apply', makeUser());
    // 5xx is retried once by the query client before the error shows.
    await user.click(await screen.findByRole('button', { name: 'Try again' }, { timeout: 4000 }));
    expect(await screen.findByText('No leave types are offered')).toBeInTheDocument();
  });
});
