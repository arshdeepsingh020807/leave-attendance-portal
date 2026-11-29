import { useState } from 'react';
import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { CalendarRange, ChevronLeft, ChevronRight, Users } from 'lucide-react';
import { Link } from 'react-router';
import { recordPaths } from '@/app/navigation';
import { usePermission } from '@/auth/AuthProvider';
import { Avatar } from '@/components/ui/Avatar';
import { Button, IconButton } from '@/components/ui/Button';
import { PageHeader, Skeleton } from '@/components/ui/Card';
import { DataTable, type Column } from '@/components/ui/DataTable';
import { Drawer } from '@/components/ui/Dialog';
import { DateInput } from '@/components/ui/Input';
import { Select } from '@/components/ui/Select';
import { StatCard } from '@/components/ui/Timeline';
import { api } from '@/lib/api';
import { queryKeys } from '@/lib/query';
import { useLookups } from '@/features/people/api';
import { useAttendanceMonth, type TeamAttendance, type TeamMember } from './api';
import { DayStatusBadge, TimeFlags } from './DayStatusBadge';
import { MonthView } from './MonthView';
import { addDays, clockTime, formatMinutes, longDateLabel } from './time';

const MY_TEAM = 'team';

function MemberMonth({ member, onClose }: { member: TeamMember | null; onClose: () => void }) {
  const [month, setMonth] = useState<string>();
  const query = useAttendanceMonth(month, member?.employee.id ?? 0, member !== null);
  return (
    <Drawer
      open={member !== null}
      onOpenChange={(open) => {
        if (!open) {
          onClose();
          setMonth(undefined);
        }
      }}
      title={member ? member.employee.name : ''}
      description={member ? `${member.employee.designation} · ${member.employee.employeeCode}` : undefined}
      className="max-w-3xl"
      footer={
        member && (
          <Button variant="secondary" asChild>
            <Link to={recordPaths.employee(member.employee.id)}>Open profile</Link>
          </Button>
        )
      }
    >
      {member && (
        <div className="flex flex-col gap-4 p-4 sm:p-5">
          <MonthView month={month} onMonthChange={setMonth} query={query} />
        </div>
      )}
    </Drawer>
  );
}

export function TeamAttendancePage() {
  const canChooseDepartment = usePermission('ATTENDANCE_MANAGE');
  const lookups = useLookups();
  const [date, setDate] = useState('');
  const [department, setDepartment] = useState(MY_TEAM);
  const [selected, setSelected] = useState<TeamMember | null>(null);
  const params = { date: date || undefined, departmentId: department === MY_TEAM ? undefined : Number(department) };
  const team = useQuery({
    queryKey: queryKeys.attendance.team(params),
    queryFn: ({ signal }) => api.get<TeamAttendance>('/api/attendance/team', params, signal),
    placeholderData: keepPreviousData,
  });
  const shown = team.data?.date;
  const summary = team.data?.summary;

  const columns: Column<TeamMember>[] = [
    {
      id: 'member',
      header: 'Member',
      cell: (row) => (
        <span className="flex items-center gap-2.5">
          <Avatar name={row.employee.name} />
          <span className="min-w-0">
            <Link to={recordPaths.employee(row.employee.id)} className="block truncate font-medium hover:underline">
              {row.employee.name}
            </Link>
            <span className="block truncate text-sm text-text-muted">{row.employee.designation}</span>
          </span>
        </span>
      ),
    },
    {
      id: 'status',
      header: 'Status',
      cell: (row) => (
        <span className="flex flex-wrap items-center gap-1">
          <DayStatusBadge status={row.status} />
          <TimeFlags late={row.late} />
          {row.leave && row.status !== 'ON_LEAVE' && row.status !== 'HALF_DAY_LEAVE' && (
            <span className="text-sm text-text-muted">{row.leave.type}</span>
          )}
        </span>
      ),
    },
    { id: 'in', header: 'Check in', cell: (row) => <span className="tabular-nums">{clockTime(row.checkIn)}</span> },
    { id: 'out', header: 'Check out', cell: (row) => <span className="tabular-nums">{clockTime(row.checkOut)}</span> },
    { id: 'worked', header: 'Worked', cell: (row) => <span className="whitespace-nowrap tabular-nums">{formatMinutes(row.workedMinutes)}</span> },
    {
      id: 'month',
      header: 'Month',
      align: 'right',
      cell: (row) => (
        <Button variant="ghost" size="sm" aria-label={`View month for ${row.employee.name}`} onClick={() => setSelected(row)}>
          <CalendarRange aria-hidden="true" />
          View month
        </Button>
      ),
    },
  ];

  const departmentOptions = [
    { value: MY_TEAM, label: 'My direct reports' },
    ...(lookups.data?.departments ?? []).map((item) => ({ value: String(item.id), label: item.name })),
  ];

  const stats: [string, number | undefined][] = [
    ['Present', summary?.present],
    ['On leave', summary?.onLeave],
    ['Absent', summary?.absent],
    ['Not checked in', summary?.notCheckedIn],
    ['Late', summary?.late],
  ];

  return (
    <>
      <PageHeader
        title="Team attendance"
        description={shown ? `Who is in, on leave or absent on ${longDateLabel(shown)}.` : 'Who is in, on leave or absent.'}
      />
      <div className="mb-4 flex flex-wrap items-end gap-2">
        <div className="flex items-center gap-1">
          <IconButton
            aria-label="Previous day"
            variant="secondary"
            icon={<ChevronLeft aria-hidden="true" />}
            disabled={!shown}
            onClick={() => shown && setDate(addDays(shown, -1))}
          />
          <DateInput aria-label="Date" value={date || shown || ''} onChange={(event) => setDate(event.target.value)} className="w-40" />
          <IconButton
            aria-label="Next day"
            variant="secondary"
            icon={<ChevronRight aria-hidden="true" />}
            disabled={!shown}
            onClick={() => shown && setDate(addDays(shown, 1))}
          />
        </div>
        {date && (
          <Button variant="ghost" onClick={() => setDate('')}>
            Today
          </Button>
        )}
        {canChooseDepartment && (
          <Select aria-label="Team" className="w-full sm:ml-auto sm:w-60" value={department} onValueChange={setDepartment} options={departmentOptions} />
        )}
      </div>
      <div className="mb-4 grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-5 [&>*:last-child]:col-span-2 sm:[&>*:last-child]:col-span-1">
        {stats.map(([label, value]) =>
          value === undefined ? (
            <Skeleton key={label} className="h-[86px]" />
          ) : (
            <StatCard key={label} label={label} value={value} hint={`of ${team.data?.members.length ?? 0}`} />
          ),
        )}
      </div>
      <DataTable
        caption="Team members"
        columns={columns}
        rows={team.data?.members}
        rowKey={(row) => row.employee.id}
        loading={team.isFetching}
        error={team.error}
        onRetry={() => void team.refetch()}
        empty={
          department === MY_TEAM
            ? { title: 'No direct reports', description: 'People who report to you appear here.' }
            : { title: 'No active employees', description: 'This department has no active employees.' }
        }
      />
      {team.data && team.data.members.length > 0 && (
        <p className="mt-3 flex items-center gap-1.5 text-sm text-text-muted">
          <Users aria-hidden="true" className="size-3.5" />
          {team.data.members.length} {team.data.members.length === 1 ? 'person' : 'people'}
        </p>
      )}
      <MemberMonth member={selected} onClose={() => setSelected(null)} />
    </>
  );
}
