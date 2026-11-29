import { useEffect, useState, type ReactNode } from 'react';
import { CalendarMinus, LogIn, LogOut, TreePalm } from 'lucide-react';
import { Badge, StatusBadge } from '@/components/ui/Badge';
import { Button } from '@/components/ui/Button';
import { Card } from '@/components/ui/Card';
import { useToast } from '@/components/ui/Toast';
import { useSingleFlight } from '@/lib/utils';
import { useAttendanceAction, type DayStatus, type TodayStatus } from './api';
import { clockTime, formatMinutes, wallTime, weekdayDate } from './format';

const dayStatuses: Partial<Record<DayStatus, string>> = {
  PRESENT: 'Full day',
  HALF_DAY: 'Half day',
  SHORT_DAY: 'Short day',
  WORKED_HOLIDAY: 'Worked on a day off',
  IN_PROGRESS: 'In progress',
};

/**
 * The server clock, ticking every second. The offset between the server's `serverTime` and the moment the response
 * arrived corrects for a wrong device clock, so the timer always counts from the server's check-in time.
 */
function useServerClock(serverTime: string, receivedAt: number, running: boolean): number {
  const offset = Date.parse(serverTime) - receivedAt;
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => {
    if (!running) return;
    const timer = window.setInterval(() => setNow(Date.now()), 1000);
    return () => window.clearInterval(timer);
  }, [running]);
  return now + offset;
}

function stopwatch(ms: number): string {
  const total = Math.max(0, Math.floor(ms / 1000));
  const parts = [Math.floor(total / 3600), Math.floor((total % 3600) / 60), total % 60];
  return parts.map((part) => String(part).padStart(2, '0')).join(':');
}

function scheduledMinutes({ startTime, endTime }: TodayStatus['schedule']): number {
  const minutes = (time: string) => Number(time.slice(0, 2)) * 60 + Number(time.slice(3, 5));
  return minutes(endTime) - minutes(startTime);
}

function Progress({ worked, scheduled }: { worked: number; scheduled: number }) {
  const share = scheduled > 0 ? Math.min(worked / scheduled, 1) : 0;
  return (
    <div className="mt-4">
      <div
        role="progressbar"
        aria-label="Time worked against the scheduled day"
        aria-valuemin={0}
        aria-valuemax={scheduled}
        aria-valuenow={Math.min(worked, scheduled)}
        aria-valuetext={`${formatMinutes(worked)} of ${formatMinutes(scheduled)}`}
        className="h-1.5 overflow-hidden rounded-full bg-subtle"
      >
        <div className="h-full rounded-full bg-accent" style={{ width: `${share * 100}%` }} />
      </div>
      <p className="mt-1.5 text-sm text-text-muted">
        {formatMinutes(worked)} of {formatMinutes(scheduled)} scheduled
      </p>
    </div>
  );
}

export function TodayCard({ today, receivedAt }: { today: TodayStatus; receivedAt: number }) {
  const toast = useToast();
  const action = useAttendanceAction();
  const record = today.record;
  const open = Boolean(record && !record.checkOut);
  const serverNow = useServerClock(today.serverTime, receivedAt, open);
  const scheduled = scheduledMinutes(today.schedule);

  const run = useSingleFlight(async (kind: 'check-in' | 'check-out') => {
    try {
      await action.mutateAsync(kind);
      toast.success(kind === 'check-in' ? 'Checked in' : 'Checked out', 'The time was recorded by the server.');
    } catch (error) {
      toast.error(kind === 'check-in' ? 'Could not check in' : 'Could not check out', (error as Error).message);
    }
  });

  let headline: string;
  let detail: ReactNode = null;
  let figure: ReactNode = null;
  if (record && open) {
    const elapsed = serverNow - Date.parse(record.checkIn);
    headline = 'You are checked in';
    figure = (
      <p className="text-[2.5rem] leading-none font-semibold tracking-tight text-text tabular-nums" aria-live="off">
        <span className="sr-only">Working time </span>
        {stopwatch(elapsed)}
      </p>
    );
    detail = <Progress worked={Math.floor(elapsed / 60_000)} scheduled={scheduled} />;
  } else if (record) {
    headline = 'Done for today';
    figure = (
      <p className="text-[2.5rem] leading-none font-semibold tracking-tight text-text">
        {formatMinutes(record.workedMinutes ?? 0)}
      </p>
    );
    detail = <Progress worked={record.workedMinutes ?? 0} scheduled={scheduled} />;
  } else if (today.leave?.session === 'FULL_DAY') {
    headline = `On ${today.leave.type.toLowerCase()} today`;
  } else if (today.dayKind === 'HOLIDAY') {
    headline = today.holiday ? `${today.holiday.name} — office closed` : 'Holiday — office closed';
  } else if (today.dayKind === 'WEEKEND') {
    headline = 'It is the weekend';
  } else {
    headline = 'You have not checked in yet';
  }

  const offDay = !record && (today.dayKind !== 'WORKING' || today.leave?.session === 'FULL_DAY');

  return (
    <Card
      title="Today"
      description={weekdayDate(today.workDate)}
      className="flex flex-col"
      actions={
        today.canCheckOut ? (
          <Button loading={action.isPending} onClick={() => void run('check-out')}>
            {!action.isPending && <LogOut aria-hidden="true" />}
            Check out
          </Button>
        ) : today.canCheckIn ? (
          <Button variant={offDay ? 'secondary' : 'primary'} loading={action.isPending} onClick={() => void run('check-in')}>
            {!action.isPending && <LogIn aria-hidden="true" />}
            {offDay ? 'Record work today' : 'Check in'}
          </Button>
        ) : undefined
      }
    >
      <div className="flex items-start gap-3">
        {offDay && (
          <span className="flex size-10 shrink-0 items-center justify-center rounded-lg bg-subtle text-text-muted">
            {today.leave ? <CalendarMinus aria-hidden="true" className="size-5" /> : <TreePalm aria-hidden="true" className="size-5" />}
          </span>
        )}
        <div className="min-w-0 flex-1">
          <p className="text-base font-medium text-text">{headline}</p>
          {figure && <div className="mt-2">{figure}</div>}
          <div className="mt-3 flex flex-wrap items-center gap-x-3 gap-y-2 text-sm text-text-muted">
            {record ? (
              <>
                <span>
                  In <span className="font-medium text-text">{wallTime(record.checkIn)}</span>
                  {record.checkOut ? (
                    <>
                      {' · '}Out <span className="font-medium text-text">{wallTime(record.checkOut)}</span>
                    </>
                  ) : (
                    <>
                      {' · '}Shift ends {clockTime(today.schedule.endTime)}
                    </>
                  )}
                </span>
                {record.late && <StatusBadge status="LATE" label="Late arrival" />}
                {record.earlyDeparture && <Badge tone="warning">Left early</Badge>}
                {record.checkOut && dayStatuses[record.status] && <Badge>{dayStatuses[record.status]}</Badge>}
              </>
            ) : (
              <span>
                Shift {clockTime(today.schedule.startTime)} – {clockTime(today.schedule.endTime)} · {today.schedule.graceMinutes} min
                grace
              </span>
            )}
            {today.leave && today.leave.session !== 'FULL_DAY' && (
              <StatusBadge status="LEAVE" label={`${today.leave.type}, ${today.leave.session === 'FIRST_HALF' ? 'first' : 'second'} half`} />
            )}
          </div>
          {detail}
        </div>
      </div>
    </Card>
  );
}
