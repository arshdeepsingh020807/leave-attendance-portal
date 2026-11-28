import { useState } from 'react';
import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { ApiError } from '@/lib/api';
import { DataTable, type Column, type SortState } from './DataTable';

interface Person {
  id: number;
  name: string;
  department: string;
}

const columns: Column<Person>[] = [
  { id: 'name', header: 'Name', cell: (row) => row.name, sortKey: 'name' },
  { id: 'department', header: 'Department', cell: (row) => row.department },
];

const people: Person[] = [
  { id: 1, name: 'Aarav Mehta', department: 'Finance' },
  { id: 2, name: 'Neha Rao', department: 'People' },
];

function renderTable(props: Partial<Parameters<typeof DataTable<Person>>[0]> = {}) {
  return render(<DataTable caption="Employees" columns={columns} rows={people} rowKey={(row) => row.id} {...props} />);
}

describe('DataTable', () => {
  it('[REQ-UI-06] renders rows inside a labelled, keyboard-scrollable region', () => {
    renderTable();
    const region = screen.getByRole('region', { name: 'Employees' });
    expect(region).toHaveAttribute('tabindex', '0');
    const table = within(region).getByRole('table', { name: 'Employees' });
    expect(within(table).getAllByRole('row')).toHaveLength(3);
    expect(within(table).getByText('Neha Rao')).toBeInTheDocument();
  });

  it('[REQ-UI-06] toggles sort direction through the header button and exposes aria-sort', async () => {
    const user = userEvent.setup();
    const onSortChange = vi.fn();
    function Harness() {
      const [sort, setSort] = useState<SortState | null>(null);
      return (
        <DataTable
          caption="Employees"
          columns={columns}
          rows={people}
          rowKey={(row) => row.id}
          sort={sort}
          onSortChange={(next) => {
            onSortChange(next);
            setSort(next);
          }}
        />
      );
    }
    render(<Harness />);
    const header = screen.getByRole('columnheader', { name: /Name/ });
    expect(header).toHaveAttribute('aria-sort', 'none');
    expect(screen.getByRole('columnheader', { name: 'Department' })).not.toHaveAttribute('aria-sort');

    const button = within(header).getByRole('button', { name: 'Name' });
    await user.click(button);
    expect(header).toHaveAttribute('aria-sort', 'ascending');
    button.focus();
    await user.keyboard('{Enter}');
    expect(header).toHaveAttribute('aria-sort', 'descending');
    expect(onSortChange.mock.calls).toEqual([[{ key: 'name', direction: 'asc' }], [{ key: 'name', direction: 'desc' }]]);
  });

  it('[REQ-UI-06] shows skeleton rows while the first page loads', () => {
    renderTable({ rows: undefined, loading: true });
    expect(screen.getByRole('table')).toHaveAttribute('aria-busy', 'true');
    expect(screen.getAllByRole('row')).toHaveLength(6);
    expect(screen.getByText('Loading…')).toBeInTheDocument();
  });

  it('[REQ-UI-06] shows the empty state with its action', () => {
    renderTable({ rows: [], empty: { title: 'No employees match', action: <button type="button">Clear filters</button> } });
    expect(screen.getByText('No employees match')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Clear filters' })).toBeInTheDocument();
  });

  it('[REQ-UI-06] shows the error state and retries', async () => {
    const onRetry = vi.fn();
    renderTable({ rows: undefined, error: new ApiError(500, 'INTERNAL', 'Something went wrong on our side.'), onRetry });
    expect(screen.getByRole('alert')).toHaveTextContent('Something went wrong on our side.');
    expect(screen.queryByRole('table')).not.toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Try again' }));
    expect(onRetry).toHaveBeenCalledOnce();
  });

  it('[REQ-UI-06] passes search text, renders toolbar filters and paginates', async () => {
    const user = userEvent.setup();
    const onSearch = vi.fn();
    const onPageChange = vi.fn();
    renderTable({
      search: { value: '', onChange: onSearch, placeholder: 'Search employees' },
      toolbar: <button type="button">Department</button>,
      pagination: { page: 0, size: 2, totalItems: 5, totalPages: 3, onPageChange },
    });
    await user.type(screen.getByRole('searchbox', { name: 'Search employees' }), 'n');
    expect(onSearch).toHaveBeenCalledWith('n');
    expect(screen.getByRole('button', { name: 'Department' })).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Next page' }));
    expect(onPageChange).toHaveBeenCalledWith(1);
  });

  it('[REQ-RPT-13] runs the CSV export once while it is in progress', async () => {
    const user = userEvent.setup();
    let finish: () => void = () => undefined;
    const onExportCsv = vi.fn(() => new Promise<void>((resolve) => (finish = resolve)));
    renderTable({ onExportCsv });
    const button = screen.getByRole('button', { name: 'Export CSV' });
    await user.click(button);
    await user.click(button);
    expect(onExportCsv).toHaveBeenCalledOnce();
    expect(button).toBeDisabled();
    finish();
    await vi.waitFor(() => expect(button).toBeEnabled());
  });
});
