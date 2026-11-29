import { Building2, History, TriangleAlert } from 'lucide-react';
import { Link } from 'react-router';
import { Badge } from '@/components/ui/Badge';
import { Card } from '@/components/ui/Card';
import { EmptyState, ErrorState } from '@/components/ui/EmptyState';
import { formatDateTime, formatRelative } from '@/lib/format';
import { useDashboard, type AdminDashboard } from './api';
import { formatNumber, formatPercent } from './format';
import { auditAction } from './labels';
import { BarList, CardLink, KpiStrip, ViewSkeleton } from './widgets';

function Roles({ data }: { data: AdminDashboard }) {
  return (
    <Card title="Users by role" description="Active accounts, counted once per role held" actions={<CardLink to="/admin/users">Manage users</CardLink>}>
      <BarList
        label="Active users by role"
        max={data.accounts.active}
        items={data.usersByRole.map((role) => ({
          key: role.role,
          label: role.name,
          value: role.users,
          display: formatNumber(role.users),
        }))}
      />
    </Card>
  );
}

function Departments({ data }: { data: AdminDashboard }) {
  const { departments } = data;
  return (
    <Card
      title="Departments"
      description={
        departments.withoutHead > 0
          ? `${departments.total} active · ${departments.withoutHead} without a head`
          : `${departments.total} active, all with a head`
      }
      actions={<CardLink to="/departments">Manage</CardLink>}
      flush
    >
      {departments.items.length === 0 ? (
        <EmptyState icon={Building2} title="No departments yet" description="Create departments to group employees and assign heads." />
      ) : (
        <div role="region" aria-label="Departments" tabIndex={0} className="overflow-x-auto">
          <table className="w-full text-base">
            <caption className="sr-only">Active departments with head count and head</caption>
            <thead>
              <tr className="border-b border-border bg-subtle text-sm text-text-muted">
                <th scope="col" className="h-9 px-5 text-left font-medium">Department</th>
                <th scope="col" className="h-9 px-3 text-right font-medium">People</th>
                <th scope="col" className="h-9 px-5 text-left font-medium">Head</th>
              </tr>
            </thead>
            <tbody>
              {departments.items.map((department) => (
                <tr key={department.id} className="border-b border-border last:border-0">
                  <th scope="row" className="h-11 px-5 text-left font-normal">
                    <Link to={`/departments/${department.id}`} className="text-text hover:underline">
                      {department.name}
                    </Link>
                    <span className="ml-2 text-xs text-text-subtle">{department.code}</span>
                  </th>
                  <td className="px-3 text-right text-text tabular-nums">{formatNumber(department.headcount)}</td>
                  <td className="px-5 sm:whitespace-nowrap">
                    {department.head ? (
                      <Link to={`/employees/${department.head.id}`} className="text-text hover:underline">
                        {department.head.name}
                      </Link>
                    ) : (
                      <Badge tone="warning">
                        <TriangleAlert aria-hidden="true" className="size-3" />
                        No head
                      </Badge>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </Card>
  );
}

function Activity({ data }: { data: AdminDashboard }) {
  return (
    <Card title="Recent administrative activity" actions={<CardLink to="/admin/audit">Audit log</CardLink>} flush>
      {data.recentActivity.length === 0 ? (
        <EmptyState icon={History} title="No activity yet" description="Changes to users, roles, departments and settings will be listed here." />
      ) : (
        <ul className="divide-y divide-border">
          {data.recentActivity.map((item) => (
            <li key={item.id} className="px-5 py-3">
              <p className="text-base font-medium text-text">{auditAction(item.action)}</p>
              <p className="text-sm break-words text-text-muted">{item.summary}</p>
              <p className="mt-0.5 text-xs break-all text-text-subtle">
                {item.actor} ·{' '}
                <time dateTime={item.createdAt} title={formatDateTime(item.createdAt)}>
                  {formatRelative(item.createdAt)}
                </time>
              </p>
            </li>
          ))}
        </ul>
      )}
    </Card>
  );
}

export function AdminView() {
  const query = useDashboard('admin');
  if (query.isPending) {
    return <ViewSkeleton blocks={['h-24 lg:col-span-12', 'h-72 lg:col-span-5', 'h-72 lg:col-span-7']} />;
  }
  if (query.isError) {
    return <ErrorState title="The administration dashboard could not be loaded" message={query.error.message} onRetry={() => void query.refetch()} />;
  }
  const data = query.data;
  const attempts = data.signIns.successful + data.signIns.failed;
  return (
    <div className="flex flex-col gap-5">
      <KpiStrip
        label="Accounts and sign-ins"
        items={[
          { label: 'Active accounts', value: data.accounts.active, to: '/admin/users' },
          { label: 'Inactive accounts', value: data.accounts.inactive, hint: 'Cannot sign in' },
          { label: 'Sign-ins, last 7 days', value: data.signIns.successful },
          {
            label: 'Failed sign-ins, last 7 days',
            value: data.signIns.failed,
            hint: attempts > 0 ? `${formatPercent(data.signIns.failed / attempts)} of attempts` : 'No attempts',
            to: '/admin/audit',
            attention: data.signIns.failed > 0,
          },
          {
            label: 'Employees without a manager',
            value: data.employeesWithoutManager,
            hint: data.employeesWithoutManager > 0 ? 'Cannot submit leave' : 'Everyone has a manager',
            to: '/employees',
            attention: data.employeesWithoutManager > 0,
          },
        ]}
      />
      <div className="grid gap-5 lg:grid-cols-12">
        <div className="flex min-w-0 flex-col gap-5 lg:col-span-5">
          <Roles data={data} />
          <Activity data={data} />
        </div>
        <div className="min-w-0 lg:col-span-7">
          <Departments data={data} />
        </div>
      </div>
    </div>
  );
}
