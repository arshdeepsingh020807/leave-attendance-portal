import { describe, expect, it } from 'vitest';

import { formatRelative } from './format';

const now = Date.parse('2026-12-10T10:00:00Z');

describe('formatRelative', () => {
  it('[REQ-UI-06] describes recent past events in words', () => {
    expect(formatRelative('2026-12-10T09:59:30Z', now)).toBe('just now');
    expect(formatRelative('2026-12-10T09:45:00Z', now)).toBe('15 minutes ago');
    expect(formatRelative('2026-12-10T07:00:00Z', now)).toBe('3 hours ago');
    expect(formatRelative('2026-12-09T08:00:00Z', now)).toBe('yesterday');
  });

  it('[REQ-UI-06] treats timestamps ahead of the browser clock as just now', () => {
    expect(formatRelative('2026-12-10T10:17:00Z', now)).toBe('just now');
    expect(formatRelative('2026-12-12T10:00:00Z', now)).toBe('just now');
  });

  it('[REQ-UI-06] falls back to the full date after four weeks', () => {
    expect(formatRelative('2026-10-01T10:00:00Z', now)).not.toMatch(/ago/);
  });
});
