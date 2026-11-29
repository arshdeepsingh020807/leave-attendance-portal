import { useState } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import { useQueryClient } from '@tanstack/react-query';
import { Building2, Pencil, Plus, Power } from 'lucide-react';
import { Controller, useForm } from 'react-hook-form';
import { Link, useParams } from 'react-router';
import { z } from 'zod';
import { recordPaths } from '@/app/navigation';
import { usePermission } from '@/auth/AuthProvider';
import { Badge } from '@/components/ui/Badge';
import { Button } from '@/components/ui/Button';
import { Card, PageHeader, Skeleton } from '@/components/ui/Card';
import { DataTable, type Column } from '@/components/ui/DataTable';
import { ConfirmDialog, Dialog } from '@/components/ui/Dialog';
import { Alert, EmptyState, ErrorState } from '@/components/ui/EmptyState';
import { FormField } from '@/components/ui/FormField';
import { Input, Textarea } from '@/components/ui/Input';
import { Select } from '@/components/ui/Select';
import { useToast } from '@/components/ui/Toast';
import { api, ApiError } from '@/lib/api';
import { formatDate } from '@/lib/format';
import { applyServerErrors } from '@/lib/forms';
import { queryKeys } from '@/lib/query';
import { useSingleFlight } from '@/lib/utils';
import { useDepartments, useDirectory, type Department, type DirectoryEntry } from './api';
import { PersonCell } from './DirectoryPage';
import { EmployeePicker } from './EmployeePicker';

const schema = z.object({
  code: z.string().trim().regex(/^[A-Za-z][A-Za-z0-9]{1,9}$/, 'Use 2 to 10 letters or digits, starting with a letter.'),
  name: z.string().trim().min(1, 'Enter a department name.').max(80, 'Use no more than 80 characters.'),
  description: z.string().trim().max(300, 'Use no more than 300 characters.'),
  head: z.object({ id: z.number(), name: z.string() }).nullable(),
});
type Values = z.infer<typeof schema>;

function useInvalidateDepartments() {
  const queryClient = useQueryClient();
  return () =>
    Promise.all([queryKeys.departments, queryKeys.lookups].map((queryKey) => queryClient.invalidateQueries({ queryKey })));
}

function DepartmentForm({ department, onDone }: { department: Department | null; onDone: () => void }) {
  const toast = useToast();
  const invalidate = useInvalidateDepartments();
  const [message, setMessage] = useState<string | null>(null);
  const form = useForm<Values>({
    resolver: zodResolver(schema),
    defaultValues: {
      code: department?.code ?? '',
      name: department?.name ?? '',
      description: department?.description ?? '',
      head: department?.head ?? null,
    },
  });
  const { errors, isSubmitting } = form.formState;

  const submit = useSingleFlight(async ({ head, ...values }: Values) => {
    setMessage(null);
    const body = { ...values, code: values.code.trim(), name: values.name.trim(), description: values.description.trim() || null, headEmployeeId: head?.id ?? null };
    try {
      if (department) await api.put(`/api/departments/${department.id}`, { ...body, version: department.version });
      else await api.post('/api/departments', body);
      await invalidate();
      toast.success(department ? 'Department updated' : 'Department created', values.name.trim());
      onDone();
    } catch (error) {
      if (error instanceof ApiError && error.code === 'DUPLICATE') {
        form.setError(/code/i.test(error.message) ? 'code' : 'name', { type: 'server', message: error.message }, { shouldFocus: true });
      } else if (error instanceof ApiError && error.code === 'BUSINESS_RULE' && /head/i.test(error.message)) {
        form.setError('head', { type: 'server', message: error.message });
      } else if (error instanceof ApiError && error.code === 'STALE_VERSION') {
        await invalidate();
        setMessage('Someone else changed this department. Close the dialog to load the latest details, then try again.');
      } else {
        setMessage(applyServerErrors(error, form.setError, ['code', 'name', 'description']));
      }
    }
  });

  return (
    <form noValidate onSubmit={form.handleSubmit(submit)} className="flex flex-col gap-4">
      {message && <Alert tone="danger">{message}</Alert>}
      <div className="grid gap-4 sm:grid-cols-[8rem_1fr]">
        <FormField label="Code" required error={errors.code?.message}>
          <Input autoComplete="off" className="uppercase" {...form.register('code')} />
        </FormField>
        <FormField label="Name" required error={errors.name?.message}>
          <Input autoComplete="off" {...form.register('name')} />
        </FormField>
      </div>
      <FormField label="Description" error={errors.description?.message}>
        <Textarea maxLength={300} {...form.register('description')} />
      </FormField>
      <FormField label="Department head" hint="Optional. Any active employee." error={errors.head?.message}>
        <Controller
          control={form.control}
          name="head"
          render={({ field }) => <EmployeePicker value={field.value} onChange={field.onChange} placeholder="No head" clearLabel="No head" />}
        />
      </FormField>
      <div className="-mx-5 -mb-5 flex flex-wrap justify-end gap-2 border-t border-border px-5 py-3">
        <Button variant="secondary" disabled={isSubmitting} onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" loading={isSubmitting}>
          {department ? 'Save changes' : 'Create department'}
        </Button>
      </div>
    </form>
  );
}

function StatusBadge({ active }: { active: boolean }) {
  return active ? <Badge tone="success">Active</Badge> : <Badge>Inactive</Badge>;
}

/** Create, edit and activate/deactivate controls shared by the list and the detail page. */
function useDepartmentActions() {
  const toast = useToast();
  const invalidate = useInvalidateDepartments();
  const [editing, setEditing] = useState<Department | 'new' | null>(null);
  const [toggling, setToggling] = useState<Department | null>(null);

  const toggle = async () => {
    if (!toggling) return;
    const active = !toggling.active;
    try {
      await api.patch(`/api/departments/${toggling.id}/status`, { active });
      toast.success(active ? 'Department activated' : 'Department deactivated', toggling.name);
    } catch (error) {
      if (error instanceof ApiError && error.code === 'DEPARTMENT_IN_USE') {
        throw new Error(`${toggling.name} still has ${toggling.headcount} active ${toggling.headcount === 1 ? 'employee' : 'employees'}. Move them to another department first.`, { cause: error });
      }
      throw error;
    } finally {
      await invalidate();
    }
  };

  const dialogs = (
    <>
      <Dialog
        open={editing !== null}
        onOpenChange={(open) => !open && setEditing(null)}
        title={editing === 'new' ? 'New department' : 'Edit department'}
      >
        {editing !== null && <DepartmentForm department={editing === 'new' ? null : editing} onDone={() => setEditing(null)} />}
      </Dialog>
      <ConfirmDialog
        open={toggling !== null}
        onOpenChange={(open) => !open && setToggling(null)}
        tone={toggling?.active ? 'danger' : 'primary'}
        title={toggling?.active ? `Deactivate ${toggling.name}?` : `Activate ${toggling?.name ?? ''}?`}
        description={
          toggling?.active
            ? 'Inactive departments cannot be chosen for new or moved employees. Departments with active employees cannot be deactivated.'
            : 'The department can be chosen for employees again.'
        }
        confirmLabel={toggling?.active ? 'Deactivate' : 'Activate'}
        onConfirm={toggle}
      />
    </>
  );
  return { create: () => setEditing('new'), edit: setEditing, toggle: setToggling, dialogs };
}

export function DepartmentsPage() {
  const canManage = usePermission('DEPARTMENT_MANAGE');
  const departments = useDepartments();
  const actions = useDepartmentActions();
  const [search, setSearch] = useState('');
  const [status, setStatus] = useState('active');
  const needle = search.trim().toLowerCase();
  const rows = departments.data?.filter(
    (item) =>
      (status === 'all' || item.active === (status === 'active')) &&
      `${item.name} ${item.code} ${item.head?.name ?? ''}`.toLowerCase().includes(needle),
  );

  const columns: Column<Department>[] = [
    {
      id: 'name',
      header: 'Department',
      cell: (row) => (
        <span className="flex min-w-44 items-center gap-2.5">
          <span className="flex size-8 shrink-0 items-center justify-center rounded-md bg-subtle text-xs font-semibold text-text-muted">{row.code}</span>
          <span className="min-w-0">
            <Link to={recordPaths.department(row.id)} className="block truncate font-medium hover:underline">
              {row.name}
            </Link>
            {row.description && <span className="block max-w-80 truncate text-sm text-text-muted">{row.description}</span>}
          </span>
        </span>
      ),
    },
    {
      id: 'head',
      header: 'Head',
      cell: (row) =>
        row.head ? (
          <Link to={recordPaths.employee(row.head.id)} className="whitespace-nowrap hover:underline">
            {row.head.name}
          </Link>
        ) : (
          <span className="text-text-subtle">—</span>
        ),
    },
    { id: 'headcount', header: 'Headcount', align: 'right', cell: (row) => <span className="tabular-nums">{row.headcount}</span> },
    { id: 'status', header: 'Status', cell: (row) => <StatusBadge active={row.active} /> },
    ...(canManage
      ? [
          {
            id: 'actions',
            header: 'Actions',
            align: 'right' as const,
            cell: (row: Department) => (
              <span className="inline-flex gap-1">
                <Button variant="ghost" size="sm" aria-label={`Edit ${row.name}`} onClick={() => actions.edit(row)}>
                  <Pencil aria-hidden="true" />
                  Edit
                </Button>
                <Button variant="ghost" size="sm" aria-label={`${row.active ? 'Deactivate' : 'Activate'} ${row.name}`} onClick={() => actions.toggle(row)}>
                  <Power aria-hidden="true" />
                  {row.active ? 'Deactivate' : 'Activate'}
                </Button>
              </span>
            ),
          },
        ]
      : []),
  ];

  return (
    <>
      <PageHeader
        title="Departments"
        description="How the organisation is structured, with heads and active headcount."
        actions={
          canManage && (
            <Button onClick={actions.create}>
              <Plus aria-hidden="true" />
              New department
            </Button>
          )
        }
      />
      <DataTable
        caption="Departments"
        columns={columns}
        rows={rows}
        rowKey={(row) => row.id}
        loading={departments.isFetching}
        error={departments.error}
        onRetry={() => void departments.refetch()}
        search={{ value: search, onChange: setSearch, placeholder: 'Search departments' }}
        toolbar={
          <Select
            aria-label="Status"
            className="w-full sm:w-36"
            value={status}
            onValueChange={setStatus}
            options={[
              { value: 'active', label: 'Active' },
              { value: 'inactive', label: 'Inactive' },
              { value: 'all', label: 'All statuses' },
            ]}
          />
        }
        empty={
          departments.data?.length === 0
            ? { title: 'No departments yet', description: canManage ? 'Create the first department to start adding employees.' : undefined }
            : { title: 'No departments match', description: 'Try a different search or status.' }
        }
      />
      {actions.dialogs}
    </>
  );
}

const MEMBER_PAGE = 20;

export function DepartmentDetailPage() {
  const id = Number(useParams().departmentId);
  const canManage = usePermission('DEPARTMENT_MANAGE');
  const canViewAll = usePermission('EMPLOYEE_VIEW_ALL');
  const departments = useDepartments();
  const actions = useDepartmentActions();
  const [page, setPage] = useState(0);
  const department = departments.data?.find((item) => item.id === id);
  const members = useDirectory({ departmentId: id, page, size: MEMBER_PAGE, sort: 'name,asc' }, Boolean(department));

  if (departments.isPending) return <Skeleton className="h-96" />;
  if (departments.isError) {
    return (
      <Card>
        <ErrorState message={departments.error.message} onRetry={() => void departments.refetch()} />
      </Card>
    );
  }
  if (!department) {
    return (
      <Card>
        <EmptyState
          icon={Building2}
          title="Department not found"
          description="It may have been removed, or the link is wrong."
          action={
            <Button variant="secondary" asChild>
              <Link to="/departments">All departments</Link>
            </Button>
          }
        />
      </Card>
    );
  }

  const columns: Column<DirectoryEntry>[] = [
    { id: 'name', header: 'Name', cell: (row) => <PersonCell id={row.id} name={row.name} detail={row.email} /> },
    { id: 'designation', header: 'Designation', cell: (row) => row.designation },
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
    { id: 'joined', header: 'Joined', cell: (row) => <span className="whitespace-nowrap">{formatDate(row.joiningDate)}</span> },
  ];

  return (
    <>
      <PageHeader
        title={
          <span className="flex flex-wrap items-center gap-2">
            {department.name}
            <Badge>{department.code}</Badge>
            <StatusBadge active={department.active} />
          </span>
        }
        description={department.description ?? undefined}
        actions={
          canManage && (
            <>
              <Button variant="secondary" onClick={() => actions.edit(department)}>
                <Pencil aria-hidden="true" />
                Edit
              </Button>
              <Button variant="secondary" onClick={() => actions.toggle(department)}>
                <Power aria-hidden="true" />
                {department.active ? 'Deactivate' : 'Activate'}
              </Button>
            </>
          )
        }
      />
      <dl className="mb-6 grid grid-cols-2 gap-3 sm:grid-cols-3">
        <div className="rounded-lg border border-border bg-surface p-4 shadow-1">
          <dt className="text-sm font-medium text-text-muted">Head</dt>
          <dd className="mt-1.5 truncate text-md font-semibold text-text">
            {department.head ? (
              <Link to={recordPaths.employee(department.head.id)} className="hover:underline">
                {department.head.name}
              </Link>
            ) : (
              <span className="font-normal text-text-subtle">Not assigned</span>
            )}
          </dd>
        </div>
        <div className="rounded-lg border border-border bg-surface p-4 shadow-1">
          <dt className="text-sm font-medium text-text-muted">Active employees</dt>
          <dd className="mt-1.5 text-md font-semibold text-text tabular-nums">{department.headcount}</dd>
        </div>
      </dl>
      <h2 className="mb-3 text-md font-semibold text-text">Members</h2>
      <DataTable
        caption={`Members of ${department.name}`}
        columns={columns}
        rows={members.data?.items}
        rowKey={(row) => row.id}
        loading={members.isFetching}
        error={members.error}
        onRetry={() => void members.refetch()}
        pagination={members.data && { ...members.data, onPageChange: setPage }}
        empty={{ title: 'No active members', description: canViewAll ? 'Inactive employees are listed in the directory.' : undefined }}
      />
      {actions.dialogs}
    </>
  );
}
