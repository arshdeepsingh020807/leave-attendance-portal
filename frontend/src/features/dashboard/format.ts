import { formatDate } from '@/lib/format';

const LOCALE = 'en-IN';
const numberFormat = new Intl.NumberFormat(LOCALE, { maximumFractionDigits: 2 });
const percentFormat = new Intl.NumberFormat(LOCALE, { style: 'percent', maximumFractionDigits: 0 });
const monthFormat = new Intl.DateTimeFormat(LOCALE, { month: 'short' });
const longMonthFormat = new Intl.DateTimeFormat(LOCALE, { month: 'long', year: 'numeric' });
const dayMonthFormat = new Intl.DateTimeFormat(LOCALE, { day: 'numeric', month: 'short' });
const weekdayOnlyFormat = new Intl.DateTimeFormat(LOCALE, { weekday: 'long' });
const weekdayFormat = new Intl.DateTimeFormat(LOCALE, { weekday: 'short', day: 'numeric', month: 'short' });

export const formatNumber = (value: number) => numberFormat.format(value);

/** A share from 0 to 1 as "42%". */
export const formatPercent = (share: number) => percentFormat.format(share);

/** API decimals ("1.50") and numbers as "1.5". */
export const formatDays = (value: number | string) => numberFormat.format(Number(value));

export function daysLabel(value: number | string): string {
  const days = Number(value);
  return `${formatDays(days)} ${days === 1 ? 'day' : 'days'}`;
}

/** 492 → "8h 12m"; 45 → "45m". */
export function formatMinutes(minutes: number): string {
  const hours = Math.floor(minutes / 60);
  const rest = Math.round(minutes % 60);
  if (hours === 0) return `${rest}m`;
  return rest === 0 ? `${hours}h` : `${hours}h ${rest}m`;
}

function localDate(isoDate: string): Date {
  const [year, month, day] = isoDate.split('-').map(Number);
  return new Date(year ?? 1970, (month ?? 1) - 1, day ?? 1);
}

/** "2026-11" → "Nov". */
export const shortMonth = (yearMonth: string) => monthFormat.format(localDate(`${yearMonth}-01`));

/** "2026-11" → "November 2026". */
export const longMonth = (yearMonth: string) => longMonthFormat.format(localDate(`${yearMonth}-01`));

/** "2026-11-04" → "4 Nov". */
export const dayMonth = (isoDate: string) => dayMonthFormat.format(localDate(isoDate));

/** "2026-11-04" → "Wednesday". */
export const weekday = (isoDate: string) => weekdayOnlyFormat.format(localDate(isoDate));

/** "2026-11-04" → "Wed, 4 Nov". */
export const weekdayDate = (isoDate: string) => weekdayFormat.format(localDate(isoDate));

/** "4 Nov" for one day, "4–6 Nov" or "28 Nov – 2 Dec 2026" for ranges. */
export function formatRange(start: string, end: string): string {
  if (start === end) return dayMonth(start);
  const [startYear, startMonth] = start.split('-');
  const [endYear, endMonth] = end.split('-');
  if (startYear !== endYear) return `${formatDate(start)} – ${formatDate(end)}`;
  if (startMonth === endMonth) return `${String(Number(start.slice(8)))}–${dayMonth(end)}`;
  return `${dayMonth(start)} – ${dayMonth(end)}`;
}

/** The wall-clock time of an offset date-time as written by the server ("2026-11-29T09:41:00+05:30" → "9:41 am"). */
export function wallTime(offsetDateTime: string): string {
  const [hours = 0, minutes = 0] = offsetDateTime.slice(11, 16).split(':').map(Number);
  const suffix = hours < 12 ? 'am' : 'pm';
  return `${hours % 12 || 12}:${String(minutes).padStart(2, '0')} ${suffix}`;
}

/** "09:30" → "9:30 am". */
export const clockTime = (time: string) => wallTime(`0000-00-00T${time}`);
