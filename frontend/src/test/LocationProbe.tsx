import { useLocation } from 'react-router';

/** Exposes the router location to the tests (hidden): `data-path` and the history `data-state`. */
export function LocationProbe() {
  const location = useLocation();
  return (
    <span
      hidden
      data-testid="location"
      data-path={location.pathname}
      data-state={JSON.stringify(location.state ?? null)}
    />
  );
}
