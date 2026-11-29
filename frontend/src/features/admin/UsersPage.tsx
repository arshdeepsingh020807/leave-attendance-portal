import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { Ellipsis, KeyRound, Power, ShieldCheck } from 'lucide-react';
import { Link } from 'react-router';
import { recordPaths } from '@/app/navigation';
import { useCurrentUser } from '@/auth/AuthProvider';
import { hasPermission, primaryRoleLabel, type Role } from '@/auth/types';
import { Badge } from '@/components/ui/Badge';
import { Button, IconButton } from '@/components/ui/Button';
import { PageHeader } from '@/components/ui/Card';
import { Checkbox } from '@/components/ui/Checkbox';
import { DataTable, type Column, type SortState } from '@/components/ui/DataTable';
import { Dialog } from '@/components/ui/Dialog';
import { Alert } from '@/components/ui/EmptyState';
import { Menu, MenuContent, MenuItem, MenuSeparator, MenuTrigger } from '@/components/ui/Menu';
import { Select } from '@/components/ui/Select';
import { useToast } from '@/components/ui/Toast';
import { api, ApiError } from '@/lib/api';
import { formatDateTime, formatRelative } from '@/lib/format';
import { queryKeys } from '@/lib/query';
import { useDebouncedValue, useSingleFlight } from '@/lib/utils';
import { usePagedList } from '@/features/attendance/api';
import { useDirectory } from '@/features/people/api';
import { PersonCell } from '@/features/people/DirectoryPage';
import { OneTimeLink } from '@/features/people/OneTimeLink';

interface UserSummary {
  userId: number;
  employeeId: number;
  email: string;
  name: string;
  employeeCode: string;
  department: string;
  roles: Role[];
  active: boolean;
  lastLoginAt: string | null;
}

const ANY = 'any';
const ROLE_CHOICES: { value: Role; label: string; description: string }[] = [
  { value: 'MANAGER', label: 'Manager', description: 'Approves leave and sees the attendance of direct reports.' },
  { value: 'HR', label: 'HR', description: 'Manages employees, attendance, leave policies and HR approvals.' },
  { value: 'ADMIN', label: 'Administrator', description: 'Manages users, roles, departments, settings and the full audit log.' },
];

/** The active people who report to an employee, so the administrator knows whom to reassign. */
function DirectReports({ employeeId, name }: { employeeId: number; name: string }) {
  const reports = useDirectory({ managerId: employeeId, page: 0, size: 50, sort: 'name,asc' });
  return (
    <Alert tone="warning">
      <p className="font-medium">{name} still manages active employees.</p>
      <p className="mt-1">Assign them a different manager first, then try again.</p>
      {reports.data && reports.data.items.length > 0 && (
        <ul className="mt-2 flex flex-col gap-1">
          {reports.data.items.map((report) => (
            <li key={report.id}>
              <Link to={`${recordPaths.employee(report.id)}/edit`} className="font-medium underline">
                {report.name}
              </Link>{' '}
              · {report.designation}
            </li>
          ))}
        </ul>
      )}
    </Alert>
  );
}

type Problem = { kind: 'reports' } | { kind: 'message'; text: string };

function explain(error: unknown): Problem {
  if (error instanceof ApiError && error.code === 'HAS_DIRECT_REPORTS') return { kind: 'reports' };
  if (error instanceof ApiError && error.code === 'LAST_ADMIN') {
    return {
      kind: 'message',
      text: 'This is the last active administrator. Give another active user the Administrator role first, so the organisation can still be managed.',
    };
  }
  return { kind: 'message', text: error instanceof Error ? error.message : 'The change could not be saved.' };
}

function ProblemAlert({ problem, user }: { problem: Problem | null; user: UserSummary }) {
  if (!problem) return null;
  return problem.kind === 'reports' ? <DirectReports employeeId={user.employeeId} name={user.name} /> : <Alert tone="danger">{problem.text}</Alert>;
}

function useUserSaved() {
  const queryClient = useQueryClient();
  return () => Promise.all([queryKeys.users.all, queryKeys.roles, queryKeys.lookups].map((queryKey) => queryClient.invalidateQueries({ queryKey })));
}

function RolesDialog({ user, onClose }: { user: UserSummary; onClose: () => void }) {
  const toast = useToast();
  const saved = useUserSaved();
  const [roles, setRoles] = useState<Role[]>(user.roles.filter((role) => role !== 'EMPLOYEE'));
  const [saving, setSaving] = useState(false);
  const [problem, setProblem] = useState<Problem | null>(null);
  const changed = ROLE_CHOICES.some(({ value }) => roles.includes(value) !== user.roles.includes(value));

  const save = useSingleFlight(async () => {
    setSaving(true);
    setProblem(null);
    try {
      await api.put(`/api/users/${user.userId}/roles`, { roles: ['EMPLOYEE', ...roles] });
      await saved();
      toast.success('Roles updated', `${user.name} is signed out and gets the new access at the next sign-in.`);
      onClose();
    } catch (error) {
      setProblem(explain(error));
    } finally {
      setSaving(false);
    }
  });

  return (
    <Dialog
      open
      onOpenChange={(open) => !open && !saving && onClose()}
      title={`Roles for ${user.name}`}
      description="Saving ends the person's sessions, so the new permissions apply from their next sign-in."
      footer={
        <>
          <Button variant="secondary" disabled={saving} onClick={onClose}>
            Cancel
          </Button>
          <Button loading={saving} disabled={!changed} onClick={() => void save()}>
            Save roles
          </Button>
        </>
      }
    >
      <div className="flex flex-col gap-4">
        <ProblemAlert problem={problem} user={user} />
        <fieldset className="flex flex-col gap-3">
          <legend className="sr-only">Roles</legend>
          <Checkbox label="Employee" description="Always assigned. Self-service leave and attendance." checked disabled onCheckedChange={() => undefined} />
          {ROLE_CHOICES.map((role) => (
            <Checkbox
              key={role.value}
              label={role.label}
              description={role.description}
              checked={roles.includes(role.value)}
              onCheckedChange={(checked) => setRoles((list) => (checked ? [...list, role.value] : list.filter((item) => item !== role.value)))}
            />
          ))}
        </fieldset>
      </div>
    </Dialog>
  );
}

function StatusDialog({ user, onClose }: { user: UserSummary; onClose: () => void }) {
  const toast = useToast();
  const saved = useUserSaved();
  const [saving, setSaving] = useState(false);
  const [problem, setProblem] = useState<Problem | null>(null);
  const deactivating = user.active;

  const save = useSingleFlight(async () => {
    setSaving(true);
    setProblem(null);
    try {
      await api.patch(`/api/users/${user.userId}/status`, { active: !deactivating });
      await saved();
      toast.success(deactivating ? 'Account deactivated' : 'Account activated', user.name);
      onClose();
    } catch (error) {
      setProblem(explain(error));
    } finally {
      setSaving(false);
    }
  });

  return (
    <Dialog
      open
      size="md"
      onOpenChange={(open) => !open && !saving && onClose()}
      title={deactivating ? `Deactivate ${user.name}?` : `Activate ${user.name}?`}
      footer={
        <>
          <Button variant="secondary" disabled={saving} onClick={onClose}>
            Cancel
          </Button>
          <Button variant={deactivating ? 'danger' : 'primary'} loading={saving} onClick={() => void save()}>
            {deactivating ? 'Deactivate account' : 'Activate account'}
          </Button>
        </>
      }
    >
      <div className="flex flex-col gap-4">
        <ProblemAlert problem={problem} user={user} />
        {deactivating ? (
          <>
            <p className="text-base text-text-muted">Their history is kept, and the account can be activated again later. Deactivating:</p>
            <ul className="flex list-disc flex-col gap-1.5 pl-5 text-base text-text">
              <li>ends every session immediately and blocks sign-in;</li>
              <li>cancels their pending leave requests;</li>
              <li>reverses approved leave that has not started yet, returning the days to the balance;</li>
              <li>sets today as their exit date and removes them from the active directory.</li>
            </ul>
          </>
        ) : (
          <p className="text-base text-text-muted">
            {user.name} can sign in again and is listed in the directory. Their exit date is cleared. Cancelled leave is not restored.
          </p>
        )}
      </div>
    </Dialog>
  );
}

function ResetLinkDialog({ user, onClose }: { user: UserSummary; onClose: () => void }) {
  const [link, setLink] = useState<{ resetUrl: string; expiresAt: string } | null>(null);
  const [saving, setSaving] = useState(false);
  const [problem, setProblem] = useState<Problem | null>(null);

  const issue = useSingleFlight(async () => {
    setSaving(true);
    setProblem(null);
    try {
      setLink(await api.post<{ resetUrl: string; expiresAt: string }>(`/api/users/${user.userId}/reset-link`));
    } catch (error) {
      setProblem(explain(error));
    } finally {
      setSaving(false);
    }
  });

  return (
    <Dialog
      open
      onOpenChange={(open) => !open && !saving && onClose()}
      title={link ? 'Password reset link' : `Issue a reset link for ${user.name}?`}
      description={link ? undefined : 'Use this when the person cannot receive email. Any earlier link for them stops working.'}
      footer={
        link ? (
          <Button onClick={onClose}>Done</Button>
        ) : (
          <>
            <Button variant="secondary" disabled={saving} onClick={onClose}>
              Cancel
            </Button>
            <Button loading={saving} onClick={() => void issue()}>
              Issue link
            </Button>
          </>
        )
      }
    >
      <ProblemAlert problem={problem} user={user} />
      {link && <OneTimeLink label={`Reset link for ${user.email}`} url={link.resetUrl} expiresAt={link.expiresAt} recipient={user.name} />}
    </Dialog>
  );
}

type Action = { kind: 'roles' | 'status' | 'reset'; user: UserSummary };

export function UsersPage() {
  const me = useCurrentUser();
  const canAssign = hasPermission(me, 'ROLE_ASSIGN');
  const [search, setSearch] = useState('');
  const q = useDebouncedValue(search.trim(), 300);
  const [role, setRole] = useState(ANY);
  const [active, setActive] = useState('true');
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(20);
  const [sort, setSort] = useState<SortState>({ key: 'name', direction: 'asc' });
  const [action, setAction] = useState<Action | null>(null);
  const params = {
    q: q || undefined,
    role: role === ANY ? undefined : role,
    active: active === ANY ? undefined : active === 'true',
    page,
    size,
    sort: `${sort.key},${sort.direction}`,
  };
  const list = usePagedList<UserSummary>(queryKeys.users.list(params), '/api/users', params);
  const reset = <T,>(setter: (value: T) => void) => (value: T) => {
    setter(value);
    setPage(0);
  };

  const columns: Column<UserSummary>[] = [
    { id: 'name', header: 'User', sortKey: 'name', cell: (row) => <PersonCell id={row.employeeId} name={row.name} detail={row.email} /> },
    { id: 'code', header: 'Employee ID', sortKey: 'code', cell: (row) => row.employeeCode },
    { id: 'department', header: 'Department', sortKey: 'department', cell: (row) => row.department },
    {
      id: 'roles',
      header: 'Roles',
      cell: (row) => (
        <span className="flex flex-wrap gap-1">
          {row.roles.map((item) => (
            <Badge key={item} tone={item === 'ADMIN' ? 'accent' : item === 'EMPLOYEE' ? 'neutral' : 'info'}>
              {primaryRoleLabel([item])}
            </Badge>
          ))}
        </span>
      ),
    },
    { id: 'status', header: 'Status', cell: (row) => (row.active ? <Badge tone="success">Active</Badge> : <Badge>Inactive</Badge>) },
    {
      id: 'login',
      header: 'Last sign-in',
      sortKey: 'lastLoginAt',
      cell: (row) =>
        row.lastLoginAt ? (
          <time dateTime={row.lastLoginAt} title={formatDateTime(row.lastLoginAt)} className="whitespace-nowrap text-sm text-text-muted">
            {formatRelative(row.lastLoginAt)}
          </time>
        ) : (
          <span className="text-sm text-text-subtle">Never</span>
        ),
    },
    {
      id: 'actions',
      header: 'Actions',
      align: 'right',
      cell: (row) => {
        const self = row.userId === me.userId;
        return (
          <Menu>
            <MenuTrigger asChild>
              <IconButton aria-label={`Actions for ${row.name}`} icon={<Ellipsis aria-hidden="true" />} />
            </MenuTrigger>
            <MenuContent>
              {canAssign && (
                <MenuItem onSelect={() => setAction({ kind: 'roles', user: row })}>
                  <ShieldCheck aria-hidden="true" />
                  Change roles
                </MenuItem>
              )}
              <MenuItem disabled={!row.active} onSelect={() => setAction({ kind: 'reset', user: row })}>
                <KeyRound aria-hidden="true" />
                Issue password reset link
              </MenuItem>
              <MenuSeparator />
              <MenuItem disabled={self} onSelect={() => setAction({ kind: 'status', user: row })}>
                <Power aria-hidden="true" />
                {self ? 'You cannot deactivate yourself' : row.active ? 'Deactivate account' : 'Activate account'}
              </MenuItem>
            </MenuContent>
          </Menu>
        );
      },
    },
  ];

  return (
    <>
      <PageHeader title="Users & access" description="Sign-in accounts, their roles and status. Every change is audited." />
      <DataTable
        caption="Users"
        columns={columns}
        rows={list.data?.items}
        rowKey={(row) => row.userId}
        loading={list.isFetching}
        error={list.error}
        onRetry={() => void list.refetch()}
        sort={sort}
        onSortChange={reset(setSort)}
        search={{ value: search, onChange: reset(setSearch), placeholder: 'Search name, email or ID' }}
        toolbar={
          <>
            <Select
              aria-label="Role"
              className="w-full sm:w-44"
              value={role}
              onValueChange={reset(setRole)}
              options={[{ value: ANY, label: 'All roles' }, { value: 'EMPLOYEE', label: 'Employee' }, ...ROLE_CHOICES]}
            />
            <Select
              aria-label="Status"
              className="w-full sm:w-36"
              value={active}
              onValueChange={reset(setActive)}
              options={[
                { value: 'true', label: 'Active' },
                { value: 'false', label: 'Inactive' },
                { value: ANY, label: 'All statuses' },
              ]}
            />
          </>
        }
        pagination={list.data && { ...list.data, onPageChange: setPage, onSizeChange: reset(setSize) }}
        empty={{ title: 'No users found', description: 'Try a different search or clear the filters.' }}
      />
      {action?.kind === 'roles' && <RolesDialog user={action.user} onClose={() => setAction(null)} />}
      {action?.kind === 'status' && <StatusDialog user={action.user} onClose={() => setAction(null)} />}
      {action?.kind === 'reset' && <ResetLinkDialog user={action.user} onClose={() => setAction(null)} />}
    </>
  );
}
