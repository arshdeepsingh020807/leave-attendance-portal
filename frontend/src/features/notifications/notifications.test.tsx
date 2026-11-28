import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { server } from '@/test/server';
import { makeUser, renderApp } from '@/test/utils';

const item = (id: number, read: boolean) => ({
  id,
  type: 'LEAVE_APPROVED',
  title: `Update ${id}`,
  body: `Details for update ${id}.`,
  link: `/leave/${id}`,
  read,
  createdAt: new Date(Date.now() - id * 3_600_000).toISOString(),
});

describe('notification centre', () => {
  it('[REQ-NOT-01] lists notifications, filters unread, paginates and marks one as read', async () => {
    const requests: string[] = [];
    const reads: string[] = [];
    server.use(
      http.get('/api/notifications/unread-count', () => HttpResponse.json({ count: 1 })),
      http.get('/api/notifications', ({ request }) => {
        const params = new URL(request.url).searchParams;
        requests.push(params.toString());
        const unreadOnly = params.get('unreadOnly') === 'true';
        const page = Number(params.get('page'));
        const items = unreadOnly ? [item(1, false)] : page === 0 ? [item(1, false), item(2, true)] : [item(3, true)];
        return HttpResponse.json({ items, page, size: 20, totalItems: unreadOnly ? 1 : 21, totalPages: unreadOnly ? 1 : 2 });
      }),
      http.post('/api/notifications/:id/read', ({ params }) => {
        reads.push(String(params.id));
        return new HttpResponse(null, { status: 204 });
      }),
    );
    const user = userEvent.setup();
    renderApp('/notifications', makeUser());

    expect(await screen.findByRole('heading', { level: 1, name: 'Notifications' })).toBeInTheDocument();
    expect(await screen.findByRole('link', { name: /Update 2/ })).toHaveAttribute('href', '/leave/2');
    expect(screen.getByText('Showing 1–20 of 21')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Mark as read' }));
    await waitFor(() => expect(reads).toEqual(['1']));

    await user.click(screen.getByRole('button', { name: 'Next page' }));
    expect(await screen.findByText('Update 3')).toBeInTheDocument();

    await user.click(screen.getByRole('tab', { name: /Unread/ }));
    const panel = await screen.findByRole('tabpanel');
    expect(await within(panel).findByText('Update 1')).toBeInTheDocument();
    expect(requests).toContain('page=0&size=20&unreadOnly=true');
    expect(requests).toContain('page=1&size=20');
  });

  it('[REQ-NOT-01] shows an empty state for each tab and marks all as read', async () => {
    let markedAll = false;
    server.use(
      http.get('/api/notifications/unread-count', () => HttpResponse.json({ count: markedAll ? 0 : 2 })),
      http.post('/api/notifications/read-all', () => {
        markedAll = true;
        return new HttpResponse(null, { status: 204 });
      }),
    );
    const user = userEvent.setup();
    renderApp('/notifications', makeUser());
    expect(await screen.findByText('No notifications yet')).toBeInTheDocument();

    const markAll = await screen.findByRole('button', { name: 'Mark all as read' });
    await waitFor(() => expect(markAll).toBeEnabled());
    await user.click(markAll);
    expect(await screen.findByText('All notifications marked as read')).toBeInTheDocument();
    await waitFor(() => expect(markAll).toBeDisabled());

    await user.click(screen.getByRole('tab', { name: 'Unread' }));
    expect(await screen.findByText('You are all caught up')).toBeInTheDocument();
  });
});
