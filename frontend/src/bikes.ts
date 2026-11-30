import type { Bike } from './api';

const TYPE_LABELS: Record<string, string> = {
  E_BIKE: 'E-bikes',
  CARGO_E_BIKE: 'Cargo e-bikes',
};
export function typeLabel(type: string): string {
  return TYPE_LABELS[type] ?? type;
}

const TYPE_ORDER = ['E_BIKE', 'CARGO_E_BIKE'];

/** Groups the e-bikes by type, keeping the order the API returned inside each group. */
export function groupByType(bikes: Bike[]): [string, Bike[]][] {
  const groups = new Map<string, Bike[]>();
  for (const bike of bikes) {
    groups.set(bike.type, [...(groups.get(bike.type) ?? []), bike]);
  }
  const rank = (type: string) => {
    const i = TYPE_ORDER.indexOf(type);
    return i === -1 ? TYPE_ORDER.length : i;
  };
  return [...groups.entries()].sort(([a], [b]) => rank(a) - rank(b) || a.localeCompare(b));
}
