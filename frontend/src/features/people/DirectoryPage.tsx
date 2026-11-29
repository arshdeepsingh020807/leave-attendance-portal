import { useState } from 'react';
import { UserPlus } from 'lucide-react';
import { Link } from 'react-router';
import { recordPaths } from '@/app/navigation';
import { usePermission } from '@/auth/AuthProvider';
import { Avatar } from '@/components/ui/Avatar';
import { Badge } from '@/components/ui/Badge';
import { Button } from '@/components/ui/Button';
import { PageHeader } from '@/components/ui/Card';
import { DataTable, type Column, type SortState } from '@/components/ui/DataTable';
import { Select } from '@/components/ui/Select';
import { formatDate } from '@/lib/format';
import { useDebouncedValue } from '@/lib/utils';
import { useDirectory, useLookups, type DirectoryEntry, type DirectoryStatus } from './api';

const ANY = 'any';

export function PersonCell({ id, name, detail }: { id: number; name: string; detail: string }) {
  return (
    <span className="flex min-w-48 items-center gap-2.5">
      <Avatar name={name} />
      <span className="min-w-0">
        <Link to={recordPaths.employee(id)} className="block truncate font-medium text-text hover:underline">
          {name}
        </Link>
        <span className="block truncate text-sm text-text-muted">{detail}</span>
      </span>
    </span>
  );
}

export function EmployeeStatusBadge({ status }: { status: DirectoryEntry['status'] }) {
  return status === 'ACTIVE' ? <Badge tone="success">Active</Badge> : <Badge>Inactive</Badge>;
}

export function DirectoryPage() {
  const canViewAll = usePermission('EMPLOYEE_VIEW_ALL');
  const canManage = usePermission('EMPLOYEE_MANAGE');
  const lookups = useLookups();
  const [search, setSearch] = useState('');
  const q = useDebouncedValue(search.trim(), 300);
  const [department, setDepartment] = useState(ANY);
  const [manager, setManager] = useState(ANY);
  const [status, setStatus] = useState<DirectoryStatus>('ACTIVE');
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(20);
  const [sort, setSort] = useState<SortState>({ key: 'name', direction: 'asc' });

  const list = useDirectory({
    q: q || undefined,
    departmentId: department === ANY ? undefined : Number(department),
    managerId: manager === ANY ? undefined : Number(manager),
    status,
    page,
    size,
    sort: `${sort.key},${sort.direction}`,
  });
  const reset = <T,>(setter: (value: T) => void) => (value: T) => {
    setter(value);
    setPage(0);
  };

  const columns: Column<DirectoryEntry>[] = [
    { id: 'name', header: 'Name', sortKey: 'name', cell: (row) => <PersonCell id={row.id} name={row.name} detail={row.email} /> },
    { id: 'code', header: 'Employee ID', sortKey: 'code', cell: (row) => <span className="tabular-nums">{row.employeeCode}</span> },
    { id: 'designation', header: 'Designation', sortKey: 'designation', cell: (row) => row.designation },
    {
      id: 'department',
      header: 'Department',
      sortKey: 'department',
      cell: (row) => (
        <Link to={recordPaths.department(row.department.id)} className="hover:underline">
          {row.department.name}
        </Link>
      ),
    },
    {
      id: 'manager',
      header: 'Manager',
      cell: (row) =>
        row.manager ? (
          <Link to={recordPaths.employee(row.manager.id)} className="whitespace-nowrap hover:underline">
            {row.manager.name}
          </Link>
        ) : (
          <span className="text-text-subtle">—</span>
        ),
    },
    { id: 'joined', header: 'Joined', sortKey: 'joiningDate', cell: (row) => <span className="whitespace-nowrap">{formatDate(row.joiningDate)}</span> },
    ...(canViewAll ? [{ id: 'status', header: 'Status', cell: (row: DirectoryEntry) => <EmployeeStatusBadge status={row.status} /> }] : []),
  ];

  return (
    <>
      <PageHeader
        title="Directory"
        description="Find colleagues by name, email or employee ID."
        actions={
          canManage && (
            <Button asChild>
              <Link to="/employees/new">
                <UserPlus aria-hidden="true" />
                Add employee
              </Link>
            </Button>
          )
        }
      />
      <DataTable
        caption="Employees"
        columns={columns}
        rows={list.data?.items}
        rowKey={(row) => row.id}
        loading={list.isFetching}
        error={list.error}
        onRetry={() => void list.refetch()}
        sort={sort}
        onSortChange={reset(setSort)}
        search={{ value: search, onChange: reset(setSearch), placeholder: 'Search name, email or ID' }}
        toolbar={
          <>
            <Select
              aria-label="Department"
              className="w-full sm:w-48"
              value={department}
              onValueChange={reset(setDepartment)}
              options={[{ value: ANY, label: 'All departments' }, ...(lookups.data?.departments ?? []).map((item) => ({ value: String(item.id), label: item.name }))]}
            />
            <Select
              aria-label="Manager"
              className="w-full sm:w-48"
              value={manager}
              onValueChange={reset(setManager)}
              options={[{ value: ANY, label: 'Any manager' }, ...(lookups.data?.managers ?? []).map((item) => ({ value: String(item.id), label: item.name }))]}
            />
            {canViewAll && (
              <Select
                aria-label="Status"
                className="w-full sm:w-36"
                value={status}
                onValueChange={(value) => reset(setStatus)(value as DirectoryStatus)}
                options={[
                  { value: 'ACTIVE', label: 'Active' },
                  { value: 'INACTIVE', label: 'Inactive' },
                  { value: 'ALL', label: 'All statuses' },
                ]}
              />
            )}
          </>
        }
        pagination={list.data && { ...list.data, onPageChange: setPage, onSizeChange: reset(setSize) }}
        empty={{ title: 'No people found', description: 'Try a different name or clear the filters.' }}
      />
    </>
  );
}
