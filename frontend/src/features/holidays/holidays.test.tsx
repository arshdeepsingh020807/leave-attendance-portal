import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { delay, http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { problem, server } from '@/test/server';
import { makeUser, renderApp } from '@/test/utils';

const year = new Date().getFullYear();
const holidays = [
  { id: 1, date: `${year}-01-26`, name: 'Republic Day', type: 'PUBLIC', description: null, version: 0 },
  { id: 2, date: `${year}-12-30`, name: 'Year-end shutdown', type: 'ORGANIZATIONAL', description: 'Offices closed', version: 3 },
];

function serveHolidays() {
  const years: string[] = [];
  server.use(
    http.get('/api/holidays', ({ request }) => {
      const requested = new URL(request.url).searchParams.get('year') ?? '';
      years.push(requested);
      return HttpResponse.json(requested === String(year) ? holidays : []);
    }),
  );
  return years;
}

describe('holidays', () => {
  it('[REQ-CAL-01] lists holidays by month, highlights the next one and switches year', async () => {
    const years = serveHolidays();
    const user = userEvent.setup();
    renderApp('/holidays', makeUser());
    expect(await screen.findByRole('heading', { name: /January/ })).toBeInTheDocument();
    const december = screen.getByRole('region', { name: /December/ });
    expect(within(december).getByText('Year-end shutdown')).toBeInTheDocument();
    expect(within(december).getByText('Organisational')).toBeInTheDocument();
    expect(within(december).getByText('Next holiday')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Add holiday' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Actions for/ })).not.toBeInTheDocument();

    await user.click(screen.getByRole('combobox', { name: 'Year' }));
    await user.click(await screen.findByRole('option', { name: String(year + 1) }));
    expect(await screen.findByText(`No holidays for ${year + 1}`)).toBeInTheDocument();
    expect(screen.getByText('HR has not published holidays for this year yet.')).toBeInTheDocument();
    expect(years).toEqual([String(year), String(year + 1)]);
  });

  it('[REQ-CAL-01] HR adds a holiday once, with validation and the re-calculation explained', async () => {
    serveHolidays();
    const posts: unknown[] = [];
    server.use(
      http.post('/api/holidays', async ({ request }) => {
        posts.push(await request.json());
        await delay(30);
        return HttpResponse.json({ id: 9, date: `${year}-11-09`, name: 'Diwali', type: 'PUBLIC', description: null, version: 0 }, { status: 201 });
      }),
    );
    const user = userEvent.setup();
    renderApp('/holidays', makeUser('HR'));
    await user.click(await screen.findByRole('button', { name: 'Add holiday' }));
    const dialog = await screen.findByRole('dialog', { name: 'Add holiday' });
    expect(within(dialog).getByText(/recalculated automatically/)).toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: 'Add holiday' }));
    expect(await within(dialog).findByText('Enter the date.')).toBeInTheDocument();
    expect(within(dialog).getByText('Enter a name.')).toBeInTheDocument();

    fireEvent.change(within(dialog).getByLabelText(/Date/), { target: { value: `${year}-11-09` } });
    await user.type(within(dialog).getByRole('textbox', { name: /Name/ }), 'Diwali');
    await user.dblClick(within(dialog).getByRole('button', { name: 'Add holiday' }));
    await waitFor(() => expect(posts).toEqual([{ date: `${year}-11-09`, name: 'Diwali', type: 'PUBLIC', description: null }]));
    expect(await screen.findByText('Holiday added')).toBeInTheDocument();
  });

  it('[REQ-LV-15] deleting asks for confirmation, explains the effect on leave and sends the version', async () => {
    serveHolidays();
    const deletes: string[] = [];
    server.use(
      http.delete('/api/holidays/:id', ({ params, request }) => {
        deletes.push(`${String(params.id)}?${new URL(request.url).searchParams.toString()}`);
        return deletes.length === 1
          ? problem(422, 'INSUFFICIENT_BALANCE', 'Removing this holiday would overdraw a balance. Adjust the balance first.')
          : new HttpResponse(null, { status: 204 });
      }),
    );
    const user = userEvent.setup();
    renderApp('/holidays', makeUser('HR'));
    await user.click(await screen.findByRole('button', { name: 'Actions for Year-end shutdown' }));
    await user.click(await screen.findByRole('menuitem', { name: 'Delete' }));
    const dialog = await screen.findByRole('alertdialog', { name: 'Delete Year-end shutdown?' });
    expect(dialog).toHaveTextContent(/becomes a working day again/);
    expect(dialog).toHaveTextContent(/recalculated automatically/);

    await user.click(within(dialog).getByRole('button', { name: 'Delete holiday' }));
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('Adjust the balance first.');
    await user.click(within(dialog).getByRole('button', { name: 'Delete holiday' }));
    await waitFor(() => expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument());
    expect(deletes).toEqual(['2?version=3', '2?version=3']);
    expect(await screen.findByText('Holiday deleted')).toBeInTheDocument();
  });

  it('[REQ-CAL-01] editing a holiday sends its version and maps a duplicate date to the form', async () => {
    serveHolidays();
    const puts: unknown[] = [];
    server.use(
      http.put('/api/holidays/:id', async ({ request }) => {
        puts.push(await request.json());
        return problem(409, 'DUPLICATE', `There is already a holiday on ${year}-01-26.`);
      }),
    );
    const user = userEvent.setup();
    renderApp('/holidays', makeUser('HR'));
    await user.click(await screen.findByRole('button', { name: 'Actions for Year-end shutdown' }));
    await user.click(await screen.findByRole('menuitem', { name: 'Edit' }));
    const dialog = await screen.findByRole('dialog', { name: 'Edit holiday' });
    fireEvent.change(within(dialog).getByLabelText(/Date/), { target: { value: `${year}-01-26` } });
    expect(within(dialog).getByText(/affects leave on both the old and the new date/)).toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: 'Save changes' }));
    expect(await within(dialog).findByText(/already a holiday/)).toBeInTheDocument();
    expect(puts).toEqual([{ date: `${year}-01-26`, name: 'Year-end shutdown', type: 'ORGANIZATIONAL', description: 'Offices closed', version: 3 }]);
  });

  it('[REQ-UI-06] shows an error with retry', async () => {
    let calls = 0;
    server.use(
      http.get('/api/holidays', () => {
        calls += 1;
        return calls === 1 ? problem(400, 'VALIDATION_FAILED', 'Choose a year between 2000 and 2100.') : HttpResponse.json(holidays);
      }),
    );
    const user = userEvent.setup();
    renderApp('/holidays', makeUser());
    await user.click(await screen.findByRole('button', { name: 'Try again' }));
    expect(await screen.findByText('Republic Day')).toBeInTheDocument();
  });
});
