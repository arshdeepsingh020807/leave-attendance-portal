import { useState, type ReactNode } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Building2, Lock, Mail, Pencil, UserRound } from 'lucide-react';
import { Link, useParams, useSearchParams } from 'react-router';
import { recordPaths } from '@/app/navigation';
import { useCurrentUser } from '@/auth/AuthProvider';
import { hasPermission, primaryRoleLabel } from '@/auth/types';
import { Avatar } from '@/components/ui/Avatar';
import { Badge } from '@/components/ui/Badge';
import { Button } from '@/components/ui/Button';
import { Card, Skeleton } from '@/components/ui/Card';
import { Alert, EmptyState, ErrorState } from '@/components/ui/EmptyState';
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/Tabs';
import { api, ApiError } from '@/lib/api';
import { formatDate } from '@/lib/format';
import { queryKeys } from '@/lib/query';
import { useAttendanceMonth } from '@/features/attendance/api';
import { MonthView } from '@/features/attendance/MonthView';
import { employmentLabel, useEmployee, type EmployeeView } from './api';
import { EmployeeStatusBadge } from './DirectoryPage';

interface Balance {
  balanceId: number;
  leaveType: { id: number; code: string; name: string; color: string; paid: boolean; requiresBalance: boolean };
  year: number;
  allocated: number;
  carried: number;
  adjusted: number;
  used: number;
  pending: number;
  available: number | null;
}

const days = new Intl.NumberFormat('en-IN', { maximumFractionDigits: 2 });

function Field({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="min-w-0">
      <dt className="text-sm text-text-muted">{label}</dt>
      <dd className="mt-0.5 text-base break-words text-text">{children ?? <span className="text-text-subtle">Not provided</span>}</dd>
    </div>
  );
}

const PersonLink = ({ person }: { person: { id: number; name: string } | null }) =>
  person ? (
    <Link to={recordPaths.employee(person.id)} className="text-accent-text hover:underline">
      {person.name}
    </Link>
  ) : (
    <span className="text-text-subtle">Not assigned</span>
  );

function Overview({ employee }: { employee: EmployeeView }) {
  const details = employee.details;
  return (
    <div className="flex flex-col gap-6">
      {employee.restricted && (
        <Alert tone="info">
          <span className="flex items-start gap-2">
            <Lock aria-hidden="true" className="mt-0.5 size-4 shrink-0" />
            You are seeing {employee.firstName}&apos;s public directory card. Personal details, attendance and leave are visible
            only to {employee.firstName}, their reporting manager, HR and administrators.
          </span>
        </Alert>
      )}
      <Card title="Employment">
        <dl className="grid gap-x-6 gap-y-4 sm:grid-cols-2 lg:grid-cols-3">
          <Field label="Employee ID">{employee.employeeCode}</Field>
          <Field label="Work email">
            <a href={`mailto:${employee.email}`} className="text-accent-text hover:underline">
              {employee.email}
            </a>
          </Field>
          <Field label="Designation">{employee.designation}</Field>
          <Field label="Department">
            <Link to={recordPaths.department(employee.department.id)} className="text-accent-text hover:underline">
              {employee.department.name}
            </Link>
          </Field>
          <Field label="Reporting manager">
            <PersonLink person={employee.manager} />
          </Field>
          <Field label="Joining date">{formatDate(employee.joiningDate)}</Field>
          <Field label="Employment type">{employmentLabel(employee.employmentType)}</Field>
          {details && (
            <>
              <Field label="Leave policy">{details.leavePolicy.name}</Field>
              <Field label="Work schedule">{details.workSchedule.name}</Field>
              <Field label="Roles">
                <span className="flex flex-wrap gap-1">
                  {details.roles.map((role) => (
                    <Badge key={role} tone={role === 'EMPLOYEE' ? 'neutral' : 'accent'}>
                      {primaryRoleLabel([role])}
                    </Badge>
                  ))}
                </span>
              </Field>
              {details.exitDate && <Field label="Exit date">{formatDate(details.exitDate)}</Field>}
            </>
          )}
        </dl>
      </Card>
    </div>
  );
}

function PersonalDetails({ employee }: { employee: EmployeeView }) {
  const details = employee.details;
  if (!details) return null;
  return (
    <Card title="Personal details" description={`${employee.firstName} keeps these up to date from their own profile.`}>
      <dl className="grid gap-x-6 gap-y-4 sm:grid-cols-2">
        <Field label="Phone">{details.phone}</Field>
        <Field label="Date of birth">{details.dateOfBirth && formatDate(details.dateOfBirth)}</Field>
        <Field label="Address">{details.address}</Field>
        <Field label="Emergency contact">
          {details.emergencyContactName &&
            `${details.emergencyContactName}${details.emergencyContactPhone ? ` · ${details.emergencyContactPhone}` : ''}`}
        </Field>
      </dl>
    </Card>
  );
}

function AttendanceTab({ employeeId }: { employeeId: number }) {
  const [month, setMonth] = useState<string>();
  const query = useAttendanceMonth(month, employeeId);
  return <MonthView month={month} onMonthChange={setMonth} query={query} />;
}

function LeaveTab({ employeeId }: { employeeId: number }) {
  const balances = useQuery({
    queryKey: queryKeys.leaveBalances(employeeId),
    queryFn: ({ signal }) => api.get<Balance[]>('/api/leave-balances', { employeeId }, signal),
  });
  if (balances.isPending) return <Skeleton className="h-64" />;
  if (balances.isError) {
    return (
      <Card>
        <ErrorState message={balances.error.message} onRetry={() => void balances.refetch()} />
      </Card>
    );
  }
  if (balances.data.length === 0) {
    return (
      <Card>
        <EmptyState title="No leave balances" description="Balances appear once leave types are set up." />
      </Card>
    );
  }
  const year = balances.data[0]?.year;
  const headings = ['Allocated', 'Carried', 'Adjusted', 'Used', 'Pending', 'Available'];
  return (
    <Card title={`Leave balances ${year ?? ''}`} description="In days. Pending days are reserved until the request is decided." flush>
      <div role="region" aria-label="Leave balances" tabIndex={0} className="relative overflow-x-auto">
        <table className="w-full border-collapse text-base">
          <thead>
            <tr className="border-b border-border bg-subtle text-sm text-text-muted">
              <th scope="col" className="h-9 px-5 text-left font-medium">
                Leave type
              </th>
              {headings.map((heading) => (
                <th key={heading} scope="col" className="h-9 px-4 text-right font-medium">
                  {heading}
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {balances.data.map((balance) => (
              <tr key={balance.balanceId} className="border-b border-border last:border-0">
                <th scope="row" className="h-11 px-5 text-left font-medium text-text">
                  <span className="flex items-center gap-2 whitespace-nowrap">
                    <span aria-hidden="true" className="size-2.5 rounded-full" style={{ backgroundColor: balance.leaveType.color }} />
                    {balance.leaveType.name}
                  </span>
                </th>
                {[balance.allocated, balance.carried, balance.adjusted, balance.used, balance.pending].map((value, index) => (
                  <td key={index} className="px-4 text-right tabular-nums text-text-muted">
                    {days.format(value)}
                  </td>
                ))}
                <td className="px-4 text-right font-semibold tabular-nums text-text">
                  {balance.available === null ? <span className="font-normal text-text-muted">Not tracked</span> : days.format(balance.available)}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </Card>
  );
}

function ProfileHeader({ employee, canEdit }: { employee: EmployeeView; canEdit: boolean }) {
  return (
    <div className="mb-6 flex flex-col gap-4 sm:flex-row sm:items-start sm:justify-between">
      <div className="flex min-w-0 items-start gap-4">
        <Avatar name={employee.name} size="lg" className="size-14 text-lg" />
        <div className="min-w-0">
          <div className="flex flex-wrap items-center gap-2">
            <h1 className="text-xl font-semibold tracking-tight text-text">{employee.name}</h1>
            <EmployeeStatusBadge status={employee.status} />
          </div>
          <p className="mt-0.5 text-base text-text-muted">
            {employee.designation} · {employee.employeeCode}
          </p>
          <p className="mt-2 flex flex-wrap items-center gap-x-4 gap-y-1 text-sm text-text-muted">
            <span className="inline-flex items-center gap-1.5">
              <Building2 aria-hidden="true" className="size-3.5" />
              <Link to={recordPaths.department(employee.department.id)} className="hover:text-text hover:underline">
                {employee.department.name}
              </Link>
            </span>
            {employee.manager && (
              <span className="inline-flex items-center gap-1.5">
                <UserRound aria-hidden="true" className="size-3.5" />
                Reports to{' '}
                <Link to={recordPaths.employee(employee.manager.id)} className="hover:text-text hover:underline">
                  {employee.manager.name}
                </Link>
              </span>
            )}
            <span className="inline-flex min-w-0 items-center gap-1.5">
              <Mail aria-hidden="true" className="size-3.5 shrink-0" />
              <a href={`mailto:${employee.email}`} className="truncate hover:text-text hover:underline">
                {employee.email}
              </a>
            </span>
          </p>
        </div>
      </div>
      {canEdit && (
        <Button variant="secondary" asChild>
          <Link to={`${recordPaths.employee(employee.id)}/edit`}>
            <Pencil aria-hidden="true" />
            Edit employee
          </Link>
        </Button>
      )}
    </div>
  );
}

export function EmployeeProfilePage() {
  const id = Number(useParams().employeeId);
  const me = useCurrentUser();
  const employee = useEmployee(id);
  const [params, setParams] = useSearchParams();

  if (employee.isPending) {
    return (
      <div aria-busy="true" className="flex flex-col gap-6">
        <div className="flex items-center gap-4">
          <Skeleton className="size-14 rounded-full" />
          <div className="flex flex-col gap-2">
            <Skeleton className="h-6 w-56" />
            <Skeleton className="h-4 w-40" />
          </div>
        </div>
        <Skeleton className="h-64" />
      </div>
    );
  }
  if (employee.isError) {
    const missing = employee.error instanceof ApiError && employee.error.status === 404;
    return (
      <Card>
        {missing ? (
          <EmptyState
            icon={UserRound}
            title="Employee not found"
            description="This person does not exist or is no longer in the directory."
            action={
              <Button variant="secondary" asChild>
                <Link to="/employees">Back to directory</Link>
              </Button>
            }
          />
        ) : (
          <ErrorState message={employee.error.message} onRetry={() => void employee.refetch()} />
        )}
      </Card>
    );
  }

  const data = employee.data;
  const self = data.id === me.employeeId;
  const managesThem = hasPermission(me, 'TEAM_VIEW') && data.manager?.id === me.employeeId;
  const tabs = [
    { value: 'overview', label: 'Overview', show: true },
    { value: 'personal', label: 'Personal details', show: !data.restricted },
    { value: 'attendance', label: 'Attendance', show: !data.restricted && (self || managesThem || hasPermission(me, 'ATTENDANCE_MANAGE')) },
    { value: 'leave', label: 'Leave', show: !data.restricted && (self || managesThem || hasPermission(me, 'LEAVE_VIEW_ALL')) },
  ].filter((tab) => tab.show);
  const requested = params.get('tab');
  const tab = tabs.some((item) => item.value === requested) ? (requested ?? 'overview') : 'overview';

  return (
    <>
      <ProfileHeader employee={data} canEdit={hasPermission(me, 'EMPLOYEE_MANAGE')} />
      <Tabs value={tab} onValueChange={(value) => setParams(value === 'overview' ? {} : { tab: value }, { replace: true })}>
        {tabs.length > 1 && (
          <TabsList aria-label="Employee sections">
            {tabs.map((item) => (
              <TabsTrigger key={item.value} value={item.value}>
                {item.label}
              </TabsTrigger>
            ))}
          </TabsList>
        )}
        <TabsContent value="overview" className={tabs.length > 1 ? undefined : 'pt-0'}>
          <Overview employee={data} />
        </TabsContent>
        <TabsContent value="personal">
          <PersonalDetails employee={data} />
        </TabsContent>
        <TabsContent value="attendance">
          <AttendanceTab employeeId={data.id} />
        </TabsContent>
        <TabsContent value="leave">
          <LeaveTab employeeId={data.id} />
        </TabsContent>
      </Tabs>
    </>
  );
}
