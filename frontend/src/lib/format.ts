const LOCALE = 'en-IN';

const dateFormat = new Intl.DateTimeFormat(LOCALE, { day: 'numeric', month: 'short', year: 'numeric' });
const dateTimeFormat = new Intl.DateTimeFormat(LOCALE, {
  day: 'numeric',
  month: 'short',
  year: 'numeric',
  hour: 'numeric',
  minute: '2-digit',
});
const relativeFormat = new Intl.RelativeTimeFormat(LOCALE, { numeric: 'auto' });

/** Formats an ISO date (`2026-11-28`) without shifting it through the browser time zone. */
export function formatDate(isoDate: string): string {
  const [year, month, day] = isoDate.split('-').map(Number);
  return dateFormat.format(new Date(year ?? 1970, (month ?? 1) - 1, day ?? 1));
}

export function formatDateTime(instant: string): string {
  return dateTimeFormat.format(new Date(instant));
}

const UNITS: [Intl.RelativeTimeFormatUnit, number][] = [
  ['week', 604_800],
  ['day', 86_400],
  ['hour', 3_600],
  ['minute', 60],
];

/**
 * "5 minutes ago", "yesterday" for past events; falls back to the full date after four weeks. A timestamp slightly
 * ahead of the browser clock (server and device clocks differ) reads "just now", never "in 17 minutes".
 */
export function formatRelative(instant: string, now: number = Date.now()): string {
  const seconds = Math.min(0, (new Date(instant).getTime() - now) / 1000);
  const abs = -seconds;
  if (abs < 60) return 'just now';
  if (abs >= 4 * 604_800) return formatDateTime(instant);
  const [unit, size] = UNITS.find(([, length]) => abs >= length) ?? ['minute', 60];
  return relativeFormat.format(Math.round(seconds / size), unit);
}

export function formatDuration(seconds: number): string {
  if (seconds < 60) return `${seconds} second${seconds === 1 ? '' : 's'}`;
  const minutes = Math.ceil(seconds / 60);
  return `${minutes} minute${minutes === 1 ? '' : 's'}`;
}
