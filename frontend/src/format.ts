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
