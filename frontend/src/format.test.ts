import { describe, expect, it } from 'vitest';
import {
  formatDay,
  formatDuration,
  formatEuros,
  formatPercent,
  localDate,
  localInputToIso,
} from './format';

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

describe('formatEuros', () => {
  it.each([
    [20, '€20.00'],
    [0.1, '€0.10'],
    [1.5, '€1.50'],
    [0, '€0.00'],
    [1234.5, '€1,234.50'],
  ])('%s → %s', (amount, expected) => {
    expect(formatEuros(amount)).toBe(expected);
  });
});

describe('formatDay', () => {
  it('shows the calendar day, whatever the time zone of the browser', () => {
    expect(formatDay('2026-12-01')).toBe('1 Dec 2026');
  });
});

describe('formatPercent', () => {
  it.each([
    [0.117, '11.7%'],
    [0.9, '90.0%'],
    [1, '100.0%'],
    [0, '0.0%'],
  ])('%s → %s', (fraction, expected) => {
    expect(formatPercent(fraction)).toBe(expected);
  });
});

describe('localDate', () => {
  it('gives the local date as YYYY-MM-DD', () => {
    expect(localDate(new Date(2026, 0, 5, 23, 30))).toBe('2026-01-05');
  });
});
