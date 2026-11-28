import { fireEvent, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { delay, http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { problem, server } from '@/test/server';
import { makeUser, renderApp } from '@/test/utils';

const profile = {
  employeeId: 11,
  employeeCode: 'EMP-0011',
  firstName: 'Priya',
  lastName: 'Sharma',
  email: 'priya.sharma@acme.test',
  designation: 'Senior Analyst',
  department: 'Finance',
  managerName: 'Arjun Nair',
  joiningDate: '2023-04-03',
  employmentType: 'FULL_TIME',
  phone: '+91 98765 43210',
  dateOfBirth: '1994-08-15',
  address: '12 MG Road, Bengaluru',
  emergencyContactName: 'Kavya Sharma',
  emergencyContactPhone: '+91 99887 66554',
  version: 4,
};

function serveProfile(onPut?: (body: unknown) => Response | Promise<Response>) {
  const puts: unknown[] = [];
  server.use(
    http.get('/api/me/profile', () => HttpResponse.json(profile)),
    http.put('/api/me/profile', async ({ request }) => {
      const body = await request.json();
      puts.push(body);
      return onPut ? onPut(body) : HttpResponse.json({ ...profile, ...(body as object), version: profile.version + 1 });
    }),
  );
  return puts;
}

describe('profile', () => {
  it('[REQ-EMP-03] shows HR-managed details as read-only text and only personal fields as inputs', async () => {
    serveProfile();
    renderApp('/account', makeUser());
    expect(await screen.findByText('EMP-0011')).toBeInTheDocument();
    expect(screen.getByText('Arjun Nair')).toBeInTheDocument();
    expect(screen.getByText('Full time')).toBeInTheDocument();
    expect(screen.getByText('3 Apr 2023')).toBeInTheDocument();
    expect(screen.queryByRole('textbox', { name: /Employee ID|Work email|Designation|Department/ })).not.toBeInTheDocument();

    const inputs = screen.getAllByRole('textbox').map((input) => input.getAttribute('name'));
    expect(inputs).toEqual(['phone', 'address', 'emergencyContactName', 'emergencyContactPhone']);
    expect(screen.getByLabelText('Date of birth')).toHaveValue('1994-08-15');
    expect(screen.getByRole('button', { name: 'Save changes' })).toBeDisabled();
  });

  it('[REQ-UI-05] validates before saving and sends only the editable fields with the version', async () => {
    const puts = serveProfile();
    const user = userEvent.setup();
    renderApp('/account', makeUser());
    const phone = await screen.findByRole('textbox', { name: 'Phone' });
    await user.clear(phone);
    await user.type(phone, 'abc');
    await user.click(screen.getByRole('button', { name: 'Save changes' }));
    expect(await screen.findByText('Enter a valid phone number, such as +91 98765 43210.')).toBeInTheDocument();
    expect(phone).toHaveAttribute('aria-invalid', 'true');
    expect(puts).toHaveLength(0);

    await user.clear(phone);
    await user.type(phone, '+91 90000 11111');
    await user.clear(screen.getByRole('textbox', { name: 'Address' }));
    await user.click(screen.getByRole('button', { name: 'Save changes' }));
    expect(await screen.findByText('Profile updated')).toBeInTheDocument();
    expect(puts).toEqual([
      {
        phone: '+91 90000 11111',
        dateOfBirth: '1994-08-15',
        address: null,
        emergencyContactName: 'Kavya Sharma',
        emergencyContactPhone: '+91 99887 66554',
        version: 4,
      },
    ]);
  });

  it('[REQ-UI-05] a double click sends one request', async () => {
    const puts = serveProfile(async (body) => {
      await delay(150);
      return HttpResponse.json({ ...profile, ...(body as object), version: 5 });
    });
    const user = userEvent.setup();
    renderApp('/account', makeUser());
    await user.type(await screen.findByRole('textbox', { name: 'Emergency contact name' }), ' K');
    await user.dblClick(screen.getByRole('button', { name: 'Save changes' }));
    expect(await screen.findByText('Profile updated')).toBeInTheDocument();
    expect(puts).toHaveLength(1);
  });

  it('[REQ-UI-05] two submits in the same tick, before the button re-renders, still send one request', async () => {
    const puts = serveProfile(async (body) => {
      await delay(100);
      return HttpResponse.json({ ...profile, ...(body as object), version: 5 });
    });
    const user = userEvent.setup();
    renderApp('/account', makeUser());
    await user.type(await screen.findByRole('textbox', { name: 'Emergency contact name' }), ' K');
    const form = screen.getByRole('button', { name: 'Save changes' }).closest('form');
    if (!form) throw new Error('form missing');
    fireEvent.submit(form);
    fireEvent.submit(form);
    expect(await screen.findByText('Profile updated')).toBeInTheDocument();
    expect(puts).toHaveLength(1);
  });

  it('[REQ-UI-05] shows server field errors on the matching inputs', async () => {
    serveProfile(() =>
      problem(400, 'VALIDATION_FAILED', 'The request contains invalid fields.', {
        errors: { emergencyContactPhone: 'Enter a valid phone number, such as +91 98765 43210.' },
      }),
    );
    const user = userEvent.setup();
    renderApp('/account', makeUser());
    await user.type(await screen.findByRole('textbox', { name: 'Emergency contact name' }), 'a');
    await user.click(screen.getByRole('button', { name: 'Save changes' }));
    const field = screen.getByRole('textbox', { name: 'Emergency contact phone' });
    await waitFor(() => expect(field).toHaveAttribute('aria-invalid', 'true'));
    expect(field).toHaveAccessibleDescription('Enter a valid phone number, such as +91 98765 43210.');
    expect(screen.queryByText('The request contains invalid fields.')).not.toBeInTheDocument();
  });

  it('explains a conflicting edit (409 STALE_VERSION)', async () => {
    serveProfile(() => problem(409, 'STALE_VERSION', 'This record was changed by someone else. Reload and try again.'));
    const user = userEvent.setup();
    renderApp('/account', makeUser());
    await user.type(await screen.findByRole('textbox', { name: 'Address' }), ', India');
    await user.click(screen.getByRole('button', { name: 'Save changes' }));
    expect(await screen.findByText(/Your profile was changed elsewhere/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Reload profile' })).toBeInTheDocument();
  });
});

describe('change password', () => {
  async function fill(current: string, next: string) {
    const user = userEvent.setup();
    await user.type(await screen.findByLabelText(/^Current password/), current);
    await user.type(screen.getByLabelText(/^New password/), next);
    await user.type(screen.getByLabelText(/^Confirm new password/), next);
    await user.click(screen.getByRole('button', { name: 'Change password' }));
  }

  it('[REQ-AUTH-04] shows WRONG_PASSWORD on the current password field', async () => {
    server.use(http.post('/api/auth/change-password', () => problem(422, 'WRONG_PASSWORD', 'The current password is incorrect.')));
    renderApp('/account/password', makeUser());
    await fill('wrong-one', 'Monsoon-Rain-2026');
    const current = screen.getByLabelText(/^Current password/);
    await waitFor(() => expect(current).toHaveAttribute('aria-invalid', 'true'));
    expect(current).toHaveAccessibleDescription('The current password is incorrect.');
  });

  it('[REQ-AUTH-04] changes the password and clears the form', async () => {
    let body: unknown;
    server.use(
      http.post('/api/auth/change-password', async ({ request }) => {
        body = await request.json();
        return new HttpResponse(null, { status: 204 });
      }),
    );
    renderApp('/account/password', makeUser());
    await fill('Old-Password-1', 'Monsoon-Rain-2026');
    expect(await screen.findByText('Password changed')).toBeInTheDocument();
    expect(body).toEqual({ currentPassword: 'Old-Password-1', newPassword: 'Monsoon-Rain-2026' });
    expect(screen.getByLabelText(/^Current password/)).toHaveValue('');
  });

  it('[REQ-AUTH-02] rejects a password containing the email name', async () => {
    let posted = false;
    server.use(http.post('/api/auth/change-password', () => ((posted = true), new HttpResponse(null, { status: 204 }))));
    renderApp('/account/password', makeUser());
    await fill('Old-Password-1', 'Priya.Sharma-2026!');
    expect(await screen.findByText('The password does not meet all the rules.')).toBeInTheDocument();
    expect(screen.getByText(/Does not contain the name part/)).toHaveTextContent('(not met yet)');
    expect(posted).toBe(false);
  });

  it('[REQ-AUTH-04] after a forced change the user continues to the home page', async () => {
    let mustChange = true;
    server.use(
      http.get('/api/auth/me', () => HttpResponse.json(makeUser('EMPLOYEE', { mustChangePassword: mustChange }))),
      http.post('/api/auth/change-password', () => {
        mustChange = false;
        return new HttpResponse(null, { status: 204 });
      }),
    );
    const { router } = renderApp('/account/password');
    expect(await screen.findByText('You need to set a new password before you can continue.')).toBeInTheDocument();
    expect(screen.queryByRole('navigation', { name: 'Account settings' })).not.toBeInTheDocument();
    await fill('Temporary-Pass-1', 'Monsoon-Rain-2026');
    await waitFor(() => expect(router.state.location.pathname).toBe('/'));
  });
});
