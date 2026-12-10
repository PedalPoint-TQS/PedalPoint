import { describe, expect, it } from 'vitest';
import { formatDuration, localInputToIso } from './format';

describe('formatDuration', () => {
  it.each([
    ['2026-12-07T09:00:00Z', '2026-12-07T09:00:59Z', '0 min'],
    ['2026-12-07T09:00:00Z', '2026-12-07T09:20:00Z', '20 min'],
    ['2026-12-07T09:00:00Z', '2026-12-07T09:59:59Z', '59 min'],
    ['2026-12-07T09:00:00Z', '2026-12-07T10:00:00Z', '1 h 00 min'],
    ['2026-12-07T09:00:00Z', '2026-12-07T11:05:00Z', '2 h 05 min'],
  ])('%s → %s is %s', (start, end, expected) => {
    expect(formatDuration(start, end)).toBe(expected);
  });
});

describe('localInputToIso', () => {
  it('converts a local date and time to an ISO instant', () => {
    expect(localInputToIso('2026-12-08T09:00')).toBe(new Date(2026, 11, 8, 9, 0).toISOString());
  });

  it.each(['', 'not a date'])('returns null for %j', (value) => {
    expect(localInputToIso(value)).toBeNull();
  });
});
