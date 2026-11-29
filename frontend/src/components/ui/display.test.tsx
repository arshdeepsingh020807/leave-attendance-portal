import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { renderUi } from '@/test/utils';
import { Avatar } from './Avatar';
import { Badge, StatusBadge, type Status } from './Badge';
import { Card, Kbd, PageHeader } from './Card';
import { Alert, EmptyState, ErrorState } from './EmptyState';
import { Pagination } from './Pagination';
import { TabNav } from './Tabs';
import { StatCard, Timeline } from './Timeline';

const STATUSES: [Status, string][] = [
  ['PENDING', 'Pending'],
  ['APPROVED', 'Approved'],
  ['REJECTED', 'Rejected'],
  ['CANCELLED', 'Cancelled'],
  ['PRESENT', 'Present'],
  ['ABSENT', 'Absent'],
  ['LATE', 'Late'],
  ['LEAVE', 'On leave'],
  ['HOLIDAY', 'Holiday'],
  ['WEEKEND', 'Weekend'],
];

describe('StatusBadge', () => {
  it.each(STATUSES)('[REQ-UI-08] shows %s with text, an icon and its own colour', (status, label) => {
    render(<StatusBadge status={status} />);
    const badge = screen.getByText(label);
    expect(badge.querySelector('svg[aria-hidden="true"]')).not.toBeNull();
    expect(badge.className).toContain(`bg-status-${status.toLowerCase()}-bg`);
  });

  it('accepts a more specific label', () => {
    render(<StatusBadge status="PENDING" label="Awaiting HR" />);
    expect(screen.getByText('Awaiting HR')).toHaveClass('bg-status-pending-bg');
  });

  it('renders a plain badge in the requested tone', () => {
    render(<Badge tone="success">Paid</Badge>);
    expect(screen.getByText('Paid')).toHaveClass('bg-success-soft', 'text-success-text');
  });
});

describe('Avatar', () => {
  it('[REQ-UI-08] shows initials, as text only when labelled, and picks the same colour for the same name', () => {
    const { container } = render(
      <>
        <Avatar name="Ravi Kumar Iyer" labelled />
        <Avatar name="Ravi Kumar Iyer" />
        <Avatar name="madhu" />
      </>,
    );
    const labelled = screen.getByRole('img', { name: 'Ravi Kumar Iyer' });
    expect(labelled).toHaveTextContent('RI');
    const [decorative, single] = Array.from(container.querySelectorAll('[aria-hidden="true"]'));
    expect(decorative).toHaveAttribute('data-initials', 'RI');
    expect(decorative).toBeEmptyDOMElement();
    expect(single).toHaveAttribute('data-initials', 'M');
    expect(decorative?.className).toContain(labelled.className);
  });
});

describe('states', () => {
  it('[REQ-UI-06] ErrorState announces the problem and retries', async () => {
    const onRetry = vi.fn();
    render(<ErrorState message="The server did not respond." onRetry={onRetry} />);
    expect(screen.getByRole('alert')).toHaveTextContent('The server did not respond.');
    await userEvent.click(screen.getByRole('button', { name: 'Try again' }));
    expect(onRetry).toHaveBeenCalledOnce();
  });

  it('EmptyState shows its title, description and action', () => {
    render(<EmptyState title="No holidays" description="Add the first holiday." action={<button type="button">Add holiday</button>} />);
    expect(screen.getByText('No holidays')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Add holiday' })).toBeInTheDocument();
  });

  it('Alert uses role=alert only for danger', () => {
    render(
      <>
        <Alert tone="danger">Failed</Alert>
        <Alert tone="warning">Heads up</Alert>
      </>,
    );
    expect(screen.getByRole('alert')).toHaveTextContent('Failed');
    expect(screen.getByRole('status')).toHaveTextContent('Heads up');
  });
});

describe('layout pieces', () => {
  it('PageHeader renders one h1 with description, actions and breadcrumbs', () => {
    render(
      <PageHeader
        title="Holidays"
        description="Public holidays for 2026."
        breadcrumbs={<nav aria-label="Breadcrumb">Settings</nav>}
        actions={<button type="button">Add holiday</button>}
      />,
    );
    expect(screen.getByRole('heading', { level: 1, name: 'Holidays' })).toBeInTheDocument();
    expect(screen.getByRole('navigation', { name: 'Breadcrumb' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Add holiday' })).toBeInTheDocument();
  });

  it('Card renders a titled region', () => {
    render(
      <Card title="Balances" description="As of today" actions={<Kbd>B</Kbd>}>
        Content
      </Card>,
    );
    expect(screen.getByRole('heading', { level: 2, name: 'Balances' })).toBeInTheDocument();
    expect(screen.getByText('B').tagName).toBe('KBD');
  });

  it('Timeline lists events in order with machine-readable times', () => {
    render(
      <Timeline
        items={[
          { id: 1, title: 'Submitted', time: '2026-11-02T04:30:00Z', timeLabel: '2 Nov 2026, 10:00 am' },
          { id: 2, title: 'Approved by manager', time: '2026-11-03T05:00:00Z', timeLabel: '3 Nov 2026, 10:30 am', tone: 'success', description: 'Enjoy the break.' },
        ]}
      />,
    );
    const items = screen.getAllByRole('listitem');
    expect(items.map((item) => item.querySelector('p')?.textContent)).toEqual(['Submitted', 'Approved by manager']);
    expect(items[1]?.querySelector('time')).toHaveAttribute('dateTime', '2026-11-03T05:00:00Z');
    expect(screen.getByText('Enjoy the break.')).toBeInTheDocument();
  });

  it('StatCard shows the value with a delta and hint', () => {
    render(<StatCard label="On leave today" value={4} delta={{ label: '+1', trend: 'up' }} hint="of 52 employees" />);
    expect(screen.getByText('On leave today')).toBeInTheDocument();
    expect(screen.getByText('4')).toBeInTheDocument();
    expect(screen.getByText('+1')).toHaveClass('text-success-text');
    expect(screen.getByText(/of 52 employees/)).toBeInTheDocument();
  });

  it('TabNav marks the current section with aria-current', () => {
    renderUi(
      <TabNav
        label="Account settings"
        items={[
          { to: '/account', label: 'Profile', end: true },
          { to: '/account/password', label: 'Password' },
        ]}
      />,
      '/account/password',
    );
    expect(screen.getByRole('link', { name: 'Password' })).toHaveAttribute('aria-current', 'page');
    expect(screen.getByRole('link', { name: 'Profile' })).not.toHaveAttribute('aria-current');
  });
});

describe('Pagination', () => {
  it('[REQ-UI-06] summarises the range and moves between pages', async () => {
    const onPageChange = vi.fn();
    render(<Pagination page={1} size={20} totalItems={45} totalPages={3} onPageChange={onPageChange} />);
    expect(screen.getByText('Showing 21–40 of 45')).toBeInTheDocument();
    expect(screen.getByText('Page 2 of 3')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Next page' }));
    await userEvent.click(screen.getByRole('button', { name: 'Previous page' }));
    expect(onPageChange.mock.calls).toEqual([[2], [0]]);
  });

  it('disables the buttons at the edges', () => {
    render(<Pagination page={0} size={20} totalItems={5} totalPages={1} onPageChange={vi.fn()} />);
    expect(screen.getByRole('button', { name: 'Previous page' })).toBeDisabled();
    expect(screen.getByRole('button', { name: 'Next page' })).toBeDisabled();
  });
});
