/**
 * Attendance times arrive as offset date-times in the organisation's time zone (2026-11-23T09:40:00+05:30), so the
 * wall-clock part is shown as sent, whatever the browser's own zone.
 */
export function clockTime(value: string | null | undefined): string {
  return value ? value.slice(11, 16) : '—';
}

/** "09:30:00" or "09:30" → "09:30". */
export function hhmm(time: string): string {
  return time.slice(0, 5);
}

/** 462 → "7h 42m". */
export function formatMinutes(minutes: number | null | undefined): string {
  if (minutes === null || minutes === undefined) return '—';
  const hours = Math.floor(minutes / 60);
  const rest = minutes % 60;
  if (hours === 0) return `${rest}m`;
  return rest === 0 ? `${hours}h` : `${hours}h ${String(rest).padStart(2, '0')}m`;
}

/** Elapsed milliseconds as a stopwatch, "07:42:05". */
export function stopwatch(ms: number): string {
  const total = Math.max(0, Math.floor(ms / 1000));
  return [Math.floor(total / 3600), Math.floor((total % 3600) / 60), total % 60]
    .map((part) => String(part).padStart(2, '0'))
    .join(':');
}

function parts(isoDate: string): [number, number, number] {
  const [year = 1970, month = 1, day = 1] = isoDate.split('-').map(Number);
  return [year, month, day];
}

/** Local-calendar Date for an ISO date, so weekdays never shift through the browser's zone. */
export function calendarDate(isoDate: string): Date {
  const [year, month, day] = parts(isoDate);
  return new Date(year, month - 1, day);
}

function iso(date: Date): string {
  const pad = (value: number) => String(value).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

export function addDays(isoDate: string, days: number): string {
  const date = calendarDate(isoDate);
  date.setDate(date.getDate() + days);
  return iso(date);
}

/** "2026-11" ± months. */
export function shiftMonth(month: string, delta: number): string {
  const [year, number] = parts(`${month}-01`);
  return iso(new Date(year, number - 1 + delta, 1)).slice(0, 7);
}

const monthFormat = new Intl.DateTimeFormat('en-IN', { month: 'long', year: 'numeric' });
const longDate = new Intl.DateTimeFormat('en-IN', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' });
const weekdayShort = new Intl.DateTimeFormat('en-IN', { weekday: 'short' });

export const monthLabel = (month: string) => monthFormat.format(calendarDate(`${month}-01`));
export const longDateLabel = (isoDate: string) => longDate.format(calendarDate(isoDate));
export const weekdayLabel = (isoDate: string) => weekdayShort.format(calendarDate(isoDate));

/** Monday-first column (0–6) of an ISO date. */
export const weekdayIndex = (isoDate: string) => (calendarDate(isoDate).getDay() + 6) % 7;
