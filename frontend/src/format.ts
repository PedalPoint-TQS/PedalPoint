// Dates from the API are ISO 8601 instants; they are shown in the browser's time zone.

const DATE_TIME = new Intl.DateTimeFormat('en-GB', { dateStyle: 'medium', timeStyle: 'short' });

export function formatDateTime(iso: string): string {
  return DATE_TIME.format(new Date(iso));
}

const EUROS = new Intl.NumberFormat('en-GB', { style: 'currency', currency: 'EUR' });

/** An amount in euros with two decimals: "€20.00". */
export function formatEuros(amount: number): string {
  return EUROS.format(amount);
}

/** Duration between two instants, rounded down to the minute: "45 min", "1 h 05 min". */
export function formatDuration(startIso: string, endIso: string): string {
  const minutes = Math.max(0, Math.floor((Date.parse(endIso) - Date.parse(startIso)) / 60_000));
  if (minutes < 60) return `${minutes} min`;
  return `${Math.floor(minutes / 60)} h ${String(minutes % 60).padStart(2, '0')} min`;
}

/** Value of an <input type="datetime-local"> (local time) as an ISO instant, or null if empty. */
export function localInputToIso(value: string): string | null {
  if (!value) return null;
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? null : date.toISOString();
}

// a day (YYYY-MM-DD) is a calendar date, not an instant: formatted in UTC so it never moves a day
const DAY = new Intl.DateTimeFormat('en-GB', { dateStyle: 'medium', timeZone: 'UTC' });

/** A YYYY-MM-DD date for people: "1 Dec 2026". */
export function formatDay(isoDate: string): string {
  return DAY.format(new Date(`${isoDate}T00:00:00Z`));
}

/** A fraction from 0 to 1 as a percentage with 1 decimal: 0.117 → "11.7%". */
export function formatPercent(fraction: number): string {
  return `${(fraction * 100).toFixed(1)}%`;
}

/** The local date of `date` as YYYY-MM-DD (the value of an <input type="date">). */
export function localDate(date: Date): string {
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const day = String(date.getDate()).padStart(2, '0');
  return `${date.getFullYear()}-${month}-${day}`;
}
