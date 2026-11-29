import { useState, useSyncExternalStore } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { CalendarClock, FilePenLine, LogIn, LogOut } from 'lucide-react';
import { Link } from 'react-router';
import { Button } from '@/components/ui/Button';
import { PageHeader, Skeleton } from '@/components/ui/Card';
import { ConfirmDialog } from '@/components/ui/Dialog';
import { Alert, ErrorState } from '@/components/ui/EmptyState';
import { useToast } from '@/components/ui/Toast';
import { api, ApiError } from '@/lib/api';
import { queryKeys } from '@/lib/query';
import { useSingleFlight } from '@/lib/utils';
import { useAttendanceMonth, useToday, type AttendanceDay, type TodayStatus } from './api';
import { CorrectionDialog, type CorrectionDefaults } from './CorrectionDialog';
import { DayStatusBadge, TimeFlags } from './DayStatusBadge';
import { MonthView } from './MonthView';
import { clockTime, formatMinutes, hhmm, longDateLabel, stopwatch } from './time';

const subscribeSeconds = (tick: () => void) => {
  const timer = window.setInterval(tick, 1000);
  return () => window.clearInterval(timer);
};
const currentSecond = () => Math.floor(Date.now() / 1000);

/**
 * The server's clock, advanced every second. The offset between the server's `serverTime` and the moment the
 * response arrived corrects a wrong or drifting device clock.
 */
function useServerNow(serverTime: string, receivedAt: number): number {
  const second = useSyncExternalStore(subscribeSeconds, currentSecond);
  return second * 1000 + (Date.parse(serverTime) - receivedAt);
}

/** Minutes past midnight in the organisation's time zone right now, read from the offset in `serverTime`. */
function orgMinutesNow(serverTime: string, receivedAt: number): number {
  const offset = /([+-])(\d{2}):(\d{2})$/.exec(serverTime);
  const offsetMinutes = offset ? (offset[1] === '-' ? -1 : 1) * (Number(offset[2]) * 60 + Number(offset[3])) : 0;
  const nowMinutes = Math.floor((Date.parse(serverTime) + (Date.now() - receivedAt)) / 60_000) + offsetMinutes;
  return ((nowMinutes % 1440) + 1440) % 1440;
}

const minutesOf = (time: string) => Number(time.slice(0, 2)) * 60 + Number(time.slice(3, 5));

function LiveTimer({ today, receivedAt }: { today: TodayStatus; receivedAt: number }) {
  const now = useServerNow(today.serverTime, receivedAt);
  const record = today.record;
  if (!record) return <span className="text-text-subtle">00:00:00</span>;
  if (record.checkOut) return <>{stopwatch((record.workedMinutes ?? 0) * 60_000)}</>;
  return <>{stopwatch(now - Date.parse(record.checkIn))}</>;
}

const sessions = { FULL_DAY: 'the whole day', FIRST_HALF: 'the morning', SECOND_HALF: 'the afternoon' };

function TodayNotice({ today }: { today: TodayStatus }) {
  const { leave, holiday, dayKind, record, canCheckIn } = today;
  if (leave?.session === 'FULL_DAY') {
    return (
      <Alert tone="warning">
        You are on approved {leave.type} today, so check-in is unavailable. If you are working after all, cancel the leave first.
      </Alert>
    );
  }
  if (leave) {
    return (
      <Alert tone="info">
        You have approved {leave.type} for {sessions[leave.session]}. The full-day and half-day thresholds are halved today.
      </Alert>
    );
  }
  if (holiday || dayKind === 'WEEKEND') {
    return (
      <Alert tone="info">
        {holiday ? `Today is ${holiday.name}, a holiday.` : 'Today is not a working day on your schedule.'} Any time you work is
        recorded as worked-holiday time, which you can claim as comp-off.
      </Alert>
    );
  }
  if (!record && !canCheckIn) {
    return <Alert tone="warning">Check-in is not available for your account today. Contact HR if this is unexpected.</Alert>;
  }
  return null;
}

function TodayCard({ today, receivedAt }: { today: TodayStatus; receivedAt: number }) {
  const queryClient = useQueryClient();
  const toast = useToast();
  const [confirmOut, setConfirmOut] = useState(false);
  const [pending, setPending] = useState<'in' | 'out' | null>(null);
  const { record, schedule } = today;

  const refresh = () => queryClient.invalidateQueries({ queryKey: queryKeys.attendance.all });

  const checkIn = useSingleFlight(async () => {
    setPending('in');
    try {
      const result = await api.post<{ checkIn: string; late: boolean }>('/api/attendance/check-in');
      toast.success(`Checked in at ${clockTime(result.checkIn)}`, result.late ? 'This counts as a late arrival.' : 'Have a good day.');
    } catch (error) {
      const stale = error instanceof ApiError && error.code === 'ALREADY_CHECKED_IN';
      toast.error(stale ? 'You have already checked in today' : 'Could not check in', stale ? 'Your status has been refreshed.' : (error as Error).message);
    } finally {
      setPending(null);
      await refresh();
    }
  });

  const checkOut = async () => {
    setPending('out');
    try {
      const result = await api.post<{ checkOut: string; workedMinutes: number }>('/api/attendance/check-out');
      toast.success(`Checked out at ${clockTime(result.checkOut)}`, `You worked ${formatMinutes(result.workedMinutes)} today.`);
    } catch (error) {
      if (error instanceof ApiError && (error.code === 'ALREADY_CHECKED_OUT' || error.code === 'NOT_CHECKED_IN')) {
        toast.error(error.message, 'Your status has been refreshed.');
        return;
      }
      throw error;
    } finally {
      setPending(null);
      await refresh();
    }
  };

  // Warn only when it really is early: a working day without afternoon leave, before the scheduled end.
  const leavingEarly =
    confirmOut &&
    today.dayKind === 'WORKING' &&
    today.leave?.session !== 'SECOND_HALF' &&
    orgMinutesNow(today.serverTime, receivedAt) < minutesOf(schedule.endTime);

  const status = record?.status ?? (today.dayKind === 'WORKING' && !today.leave ? 'NOT_CHECKED_IN' : undefined);

  return (
    <section aria-labelledby="today-heading" className="rounded-lg border border-border bg-surface shadow-1">
      <div className="flex flex-col gap-5 p-5 md:flex-row md:items-center md:justify-between">
        <div className="min-w-0">
          <p className="text-sm font-medium text-text-muted">Today</p>
          <h2 id="today-heading" className="mt-0.5 text-lg font-semibold text-text">
            {longDateLabel(today.workDate)}
          </h2>
          <p className="mt-1 flex items-center gap-1.5 text-sm text-text-muted">
            <CalendarClock aria-hidden="true" className="size-3.5" />
            Schedule {hhmm(schedule.startTime)}–{hhmm(schedule.endTime)} · {schedule.graceMinutes} min grace
          </p>
          <div className="mt-3 flex flex-wrap items-center gap-1.5">
            {status && <DayStatusBadge status={status} />}
            {record && <TimeFlags late={record.late} earlyDeparture={record.earlyDeparture} />}
          </div>
        </div>
        <div className="flex flex-col gap-4 sm:flex-row sm:items-center md:gap-8">
          <dl className="grid grid-cols-3 gap-4 sm:gap-6">
            <div>
              <dt className="text-sm text-text-muted">Check in</dt>
              <dd className="mt-0.5 text-md font-semibold text-text tabular-nums">{clockTime(record?.checkIn)}</dd>
            </div>
            <div>
              <dt className="text-sm text-text-muted">Check out</dt>
              <dd className="mt-0.5 text-md font-semibold text-text tabular-nums">{clockTime(record?.checkOut)}</dd>
            </div>
            <div>
              <dt className="text-sm text-text-muted">{record?.checkOut ? 'Worked' : 'Working time'}</dt>
              <dd className="mt-0.5 text-md font-semibold text-text tabular-nums">
                {/* The timer role sits inside the <dd>, which must keep its definition role. */}
                <span role="timer" aria-live="off">
                  <LiveTimer today={today} receivedAt={receivedAt} />
                </span>
              </dd>
            </div>
          </dl>
          {today.canCheckIn && (
            <Button size="lg" className="sm:min-w-36" loading={pending === 'in'} onClick={() => void checkIn()}>
              {pending !== 'in' && <LogIn aria-hidden="true" />}
              Check in
            </Button>
          )}
          {today.canCheckOut && (
            <Button size="lg" variant="secondary" className="sm:min-w-36" loading={pending === 'out'} onClick={() => setConfirmOut(true)}>
              {pending !== 'out' && <LogOut aria-hidden="true" />}
              Check out
            </Button>
          )}
          {record?.checkOut && <p className="text-sm text-text-muted sm:max-w-40">Your day is complete. See you tomorrow.</p>}
        </div>
      </div>
      <div className="px-5 pb-5 empty:hidden">
        <TodayNotice today={today} />
      </div>
      <ConfirmDialog
        open={confirmOut}
        onOpenChange={setConfirmOut}
        tone="primary"
        title="Check out for today?"
        description={
          leavingEarly
            ? `You cannot check in again today. It is before ${hhmm(schedule.endTime)}, so this is recorded as an early departure.`
            : 'You cannot check in again today.'
        }
        confirmLabel="Check out"
        onConfirm={checkOut}
      />
    </section>
  );
}

export function MyAttendancePage() {
  const today = useToday();
  const [month, setMonth] = useState<string>();
  const monthQuery = useAttendanceMonth(month);
  const [correction, setCorrection] = useState<CorrectionDefaults | null>(null);
  const workDate = today.data?.workDate;

  const requestCorrection = (day?: AttendanceDay) => {
    const schedule = today.data?.schedule;
    setCorrection({
      workDate: day?.date,
      checkIn: day?.checkIn ? clockTime(day.checkIn) : schedule && hhmm(schedule.startTime),
      checkOut: day?.checkOut ? clockTime(day.checkOut) : schedule && hhmm(schedule.endTime),
    });
  };

  return (
    <>
      <PageHeader
        title="My attendance"
        description="Check in and out, and review your monthly attendance."
        actions={
          <>
            <Button variant="secondary" asChild>
              <Link to="/attendance/corrections">Correction requests</Link>
            </Button>
            <Button variant="secondary" onClick={() => requestCorrection()}>
              <FilePenLine aria-hidden="true" />
              Request correction
            </Button>
          </>
        }
      />
      <div className="flex flex-col gap-6">
        {today.isPending ? (
          <Skeleton className="h-40" />
        ) : today.isError ? (
          <div className="rounded-lg border border-border bg-surface shadow-1">
            <ErrorState title="Today's attendance could not be loaded" message={today.error.message} onRetry={() => void today.refetch()} />
          </div>
        ) : (
          <TodayCard today={today.data} receivedAt={today.dataUpdatedAt} />
        )}
        <MonthView month={month} onMonthChange={setMonth} query={monthQuery} today={workDate} onRequestCorrection={requestCorrection} />
      </div>
      <CorrectionDialog
        open={correction !== null}
        onOpenChange={(open) => !open && setCorrection(null)}
        today={workDate}
        defaults={correction ?? undefined}
      />
    </>
  );
}
