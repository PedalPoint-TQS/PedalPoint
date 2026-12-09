import type { Bike, BikeType } from './api';

const TYPE_LABELS: Record<string, string> = {
  E_BIKE: 'E-bikes',
  CARGO_E_BIKE: 'Cargo e-bikes',
};
export function typeLabel(type: string): string {
  return TYPE_LABELS[type] ?? type;
}

const TYPE_NAMES: Record<string, string> = {
  E_BIKE: 'E-bike',
  CARGO_E_BIKE: 'Cargo e-bike',
};
/** Singular name of a type, e.g. "Cargo e-bike". */
export function typeName(type: string): string {
  return TYPE_NAMES[type] ?? type;
}

/** All the e-bike types, in the order they are shown. */
export const TYPE_ORDER: BikeType[] = ['E_BIKE', 'CARGO_E_BIKE'];

/** Groups the e-bikes by type, keeping the order the API returned inside each group. */
export function groupByType(bikes: Bike[]): [string, Bike[]][] {
  const groups = new Map<string, Bike[]>();
  for (const bike of bikes) {
    groups.set(bike.type, [...(groups.get(bike.type) ?? []), bike]);
  }
  const rank = (type: string) => {
    return isBikeType(type) ? TYPE_ORDER.indexOf(type) : TYPE_ORDER.length;
  };
  return [...groups.entries()].sort(([a], [b]) => rank(a) - rank(b) || a.localeCompare(b));
}

function isBikeType(type: string): type is BikeType {
  return (TYPE_ORDER as readonly string[]).includes(type);
}
