import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { problem, server, setCsrfCookie } from '@/test/server';
import { makeUser, renderApp } from '@/test/utils';

const withEmailReset = () =>
  server.use(http.get('/api/auth/config', () => HttpResponse.json({ organizationName: 'Acme Analytics', passwordResetByEmail: true })));

async function fillSignIn(email = 'priya.sharma@acme.test', password = 'Correct-Horse-9') {
  const user = userEvent.setup();
  await user.type(await screen.findByRole('textbox', { name: /Email/ }), email);
  await user.type(screen.getByLabelText(/^Password/), password);
  await user.click(screen.getByRole('button', { name: 'Sign in' }));
  return user;
}

describe('sign in', () => {
  it('[REQ-AUTH-01] signs in, rotates the CSRF token and returns to the requested page', async () => {
    const calls: string[] = [];
    const me = makeUser();
    let signedIn = false;
    server.use(
      http.get('/api/auth/csrf', () => {
        calls.push('csrf');
        setCsrfCookie(signedIn ? 'after-login' : 'before-login');
        return new HttpResponse(null, { status: 204 });
      }),
      http.post('/api/auth/login', async ({ request }) => {
        calls.push(`login:${request.headers.get('X-XSRF-TOKEN')}`);
        expect(await request.json()).toEqual({ email: 'priya.sharma@acme.test', password: 'Correct-Horse-9' });
        signedIn = true;
        return HttpResponse.json(me);
      }),
    );
    const { router } = renderApp('/notifications');
    await waitFor(() => expect(router.state.location.pathname).toBe('/login'));
    expect(router.state.location.search).toBe('?next=%2Fnotifications');
    expect(await screen.findByText('Use your Acme Analytics work email and password.')).toBeInTheDocument();

    await fillSignIn();
    expect(await screen.findByRole('heading', { level: 1, name: 'Notifications' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/notifications');
    expect(calls).toEqual(['csrf', 'login:before-login', 'csrf']);
    expect(document.cookie).toContain('XSRF-TOKEN=after-login');
  });

  it('[REQ-UI-05] validates the fields before sending anything', async () => {
    let posted = false;
    server.use(http.post('/api/auth/login', () => ((posted = true), HttpResponse.json({}))));
    renderApp('/login');
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Sign in' }));
    expect(await screen.findByText('Enter your email.')).toBeInTheDocument();
    expect(screen.getByText('Enter your password.')).toBeInTheDocument();
    expect(screen.getByRole('textbox', { name: /Email/ })).toHaveAttribute('aria-invalid', 'true');
    await user.type(screen.getByRole('textbox', { name: /Email/ }), 'not-an-email');
    await user.click(screen.getByRole('button', { name: 'Sign in' }));
    expect(await screen.findByText('Enter a valid email.')).toBeInTheDocument();
    expect(posted).toBe(false);
  });

  it('[REQ-E2E-02] shows one generic message for wrong credentials and clears the password', async () => {
    server.use(http.post('/api/auth/login', () => problem(401, 'INVALID_CREDENTIALS', 'The email or password is incorrect.')));
    renderApp('/login');
    await fillSignIn();
    expect(await screen.findByRole('alert')).toHaveTextContent('The email or password is incorrect.');
    expect(screen.getByLabelText(/^Password/)).toHaveValue('');
  });

  it('[REQ-AUTH-06] tells the user how long to wait when sign-in is rate limited', async () => {
    server.use(
      http.post('/api/auth/login', () =>
        problem(429, 'RATE_LIMITED', 'Too many attempts. Try again later.', { retryAfterSeconds: 95 }),
      ),
    );
    renderApp('/login');
    await fillSignIn();
    expect(await screen.findByRole('alert')).toHaveTextContent('Too many sign-in attempts. Try again in 2 minutes.');
  });

  it('[REQ-UI-10] shows the expired-session banner', async () => {
    renderApp('/login?expired=1&next=%2Faccount');
    expect(await screen.findByText('Your session has expired. Sign in again.')).toBeInTheDocument();
  });

  it('offers "Forgot password?" only when email reset is enabled', async () => {
    const first = renderApp('/login');
    expect(await screen.findByText(/Ask HR or an administrator for a reset link/)).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Forgot password?' })).not.toBeInTheDocument();
    first.unmount();

    withEmailReset();
    renderApp('/login');
    expect(await screen.findByRole('link', { name: 'Forgot password?' })).toHaveAttribute('href', '/forgot-password');
  });

  it('[REQ-AUTH-01] ignores an off-site "next" target', async () => {
    server.use(http.post('/api/auth/login', () => HttpResponse.json(makeUser())));
    const { router } = renderApp('/login?next=%2F%2Fevil.example');
    await fillSignIn();
    await waitFor(() => expect(router.state.location.pathname).toBe('/'));
  });
});

describe('session', () => {
  it('[REQ-UI-10] an expired session returns the user to sign-in with the page to come back to', async () => {
    server.use(http.get('/api/notifications', () => problem(401, 'SESSION_EXPIRED', 'Your session has expired. Sign in again.')));
    const { router } = renderApp('/notifications?tab=all', makeUser());
    expect(await screen.findByText('Your session has expired. Sign in again.')).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/login');
    expect(new URLSearchParams(router.state.location.search).get('next')).toBe('/notifications?tab=all');
  });

  it('[REQ-AUTH-01] signs out, refreshes the CSRF token and returns to sign-in', async () => {
    const calls: string[] = [];
    server.use(
      http.post('/api/auth/logout', () => (calls.push('logout'), new HttpResponse(null, { status: 204 }))),
      http.get('/api/auth/csrf', () => (calls.push('csrf'), new HttpResponse(null, { status: 204 }))),
    );
    const { router } = renderApp('/', makeUser());
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Account menu for Priya Sharma' }));
    await user.click(await screen.findByRole('menuitem', { name: 'Sign out' }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/login'));
    expect(calls).toEqual(['logout', 'csrf']);
    expect(await screen.findByRole('heading', { name: 'Sign in' })).toBeInTheDocument();
  });

  it('[REQ-AUTH-04] forces a password change before anything else', async () => {
    const { router } = renderApp('/notifications', makeUser('EMPLOYEE', { mustChangePassword: true }));
    expect(await screen.findByText('You need to set a new password before you can continue.')).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/account/password');
  });
});

describe('forgot password', () => {
  it('[REQ-AUTH-05] always shows the same confirmation after sending the request', async () => {
    withEmailReset();
    let body: unknown;
    server.use(
      http.post('/api/auth/forgot-password', async ({ request }) => {
        body = await request.json();
        return new HttpResponse(null, { status: 202 });
      }),
    );
    renderApp('/forgot-password');
    const user = userEvent.setup();
    await user.type(await screen.findByRole('textbox', { name: /Email/ }), 'someone@acme.test');
    await user.click(screen.getByRole('button', { name: 'Send reset link' }));
    expect(await screen.findByText(/If an account exists for that email, we have sent a link/)).toBeInTheDocument();
    expect(body).toEqual({ email: 'someone@acme.test' });
  });

  it('is not reachable when email reset is disabled', async () => {
    const { router } = renderApp('/forgot-password');
    await waitFor(() => expect(router.state.location.pathname).toBe('/login'));
  });
});

describe('reset password', () => {
  async function fillReset(password = 'Monsoon-Rain-2026') {
    const user = userEvent.setup();
    await user.type(await screen.findByLabelText(/^New password/), password);
    await user.type(screen.getByLabelText(/^Confirm new password/), password);
    await user.click(screen.getByRole('button', { name: 'Set password' }));
  }

  it('[REQ-AUTH-05] sets the password with the token from the link', async () => {
    let body: unknown;
    server.use(
      http.post('/api/auth/reset-password', async ({ request }) => {
        body = await request.json();
        return new HttpResponse(null, { status: 204 });
      }),
    );
    renderApp('/reset-password?token=abc123');
    await fillReset();
    expect(await screen.findByText('Your password has been set. Sign in with your new password.')).toBeInTheDocument();
    expect(body).toEqual({ token: 'abc123', newPassword: 'Monsoon-Rain-2026' });
  });

  it('[REQ-AUTH-05] explains an expired or used link (410 TOKEN_INVALID)', async () => {
    withEmailReset();
    server.use(http.post('/api/auth/reset-password', () => problem(410, 'TOKEN_INVALID', 'This link is invalid or has expired.')));
    renderApp('/reset-password?token=used');
    await fillReset();
    expect(await screen.findByRole('alert')).toHaveTextContent('This link is invalid or has expired.');
    expect(screen.getByRole('link', { name: 'Request a new link' })).toHaveAttribute('href', '/forgot-password');
  });

  it('[REQ-AUTH-02] shows the password rules live and blocks weak passwords', async () => {
    let posted = false;
    server.use(http.post('/api/auth/reset-password', () => ((posted = true), new HttpResponse(null, { status: 204 }))));
    renderApp('/reset-password?token=abc');
    const user = userEvent.setup();
    const input = await screen.findByLabelText(/^New password/);
    expect(screen.getByText(/At least 12 characters/)).toHaveTextContent('(not met yet)');
    await user.type(input, 'longenoughpassword');
    expect(screen.getByText(/At least 12 characters/)).toHaveTextContent('(met)');
    expect(screen.getByText(/At least three of/)).toHaveTextContent('(not met yet)');
    await user.type(screen.getByLabelText(/^Confirm new password/), 'longenoughpassword');
    await user.click(screen.getByRole('button', { name: 'Set password' }));
    expect(await screen.findByText('The password does not meet all the rules.')).toBeInTheDocument();
    expect(posted).toBe(false);
  });

  it('treats a link without a token as invalid', async () => {
    renderApp('/reset-password');
    expect(await screen.findByRole('alert')).toHaveTextContent('This link is invalid or has expired.');
  });
});
