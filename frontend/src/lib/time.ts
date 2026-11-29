/**
 * The organisation's clock. Dates such as "today" and "this year" follow the organisation's time zone and the
 * server's time, not the device: a laptop in another zone or with a wrong clock must still see the right day.
 * Set from every /api/auth/me and sign-in response; before that, the device clock and zone are used.
 */
let zone: string | undefined;
let skewMs = 0;

export function setOrgClock(timezone: string, serverTime: string, receivedAt: number = Date.now()) {
  zone = timezone;
  skewMs = Date.parse(serverTime) - receivedAt;
}

const orgNow = (): number => Date.now() + skewMs;

/** Today's date as yyyy-mm-dd in the organisation's time zone. */
export function orgToday(): string {
  return new Intl.DateTimeFormat('en-CA', { timeZone: zone, year: 'numeric', month: '2-digit', day: '2-digit' }).format(orgNow());
}

export const orgYear = (): number => Number(orgToday().slice(0, 4));

/** The hour of the day (0–23) in the organisation's time zone. */
export function orgHour(): number {
  return Number(new Intl.DateTimeFormat('en-GB', { timeZone: zone, hour: '2-digit', hourCycle: 'h23' }).format(orgNow()));
}
