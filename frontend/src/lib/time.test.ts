import { afterEach, describe, expect, it, vi } from 'vitest';

import { orgToday, orgYear, setOrgClock } from './time';

afterEach(() => {
  vi.useRealTimers();
});

describe('organisation clock', () => {
  it('[REQ-ATT-06] uses the server date even when the device clock is wrong', () => {
    vi.useFakeTimers({ now: Date.parse('2026-11-29T06:00:00Z') });
    setOrgClock('Asia/Kolkata', '2026-12-01T09:15:00+05:30');
    expect(orgToday()).toBe('2026-12-01');
    vi.advanceTimersByTime(15 * 3_600_000);
    expect(orgToday()).toBe('2026-12-02');
  });

  it('[REQ-ATT-06] follows the organisation time zone, not the device zone', () => {
    vi.useFakeTimers({ now: Date.parse('2026-12-31T19:00:00Z') });
    setOrgClock('Asia/Kolkata', '2026-12-31T19:00:00Z');
    expect(orgToday()).toBe('2027-01-01');
    expect(orgYear()).toBe(2027);
    setOrgClock('America/New_York', '2026-12-31T19:00:00Z');
    expect(orgToday()).toBe('2026-12-31');
  });
});
