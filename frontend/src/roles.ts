// The roles come from the "roles" claim of the JWT the app already keeps. They only decide what the
// UI shows: the backend checks the token on every call (403 for a missing role).

/** The "roles" claim of a JWT, or [] when the token is missing or cannot be read. */
export function rolesOf(token: string | null): string[] {
  const payload = token?.split('.')[1];
  if (!payload) return [];
  try {
    const base64 = payload.replace(/-/g, '+').replace(/_/g, '/');
    const claims: unknown = JSON.parse(atob(base64.padEnd(Math.ceil(base64.length / 4) * 4, '=')));
    const roles = claims && typeof claims === 'object' ? (claims as { roles?: unknown }).roles : [];
    return Array.isArray(roles) ? roles.filter((r): r is string => typeof r === 'string') : [];
  } catch {
    return [];
  }
}

/** Operators and admins manage the fleet (the backend allows /api/operator/** to both). */
export function canManageFleet(roles: string[]): boolean {
  return roles.includes('OPERATOR') || roles.includes('ADMIN');
}

/** Technicians work on the tickets assigned to them (GET /api/technician/tickets). */
export function isTechnician(roles: string[]): boolean {
  return roles.includes('TECHNICIAN');
}

/** The university manager and admins manage the service (the backend allows /api/client/** to both). */
export function canManageService(roles: string[]): boolean {
  return roles.includes('CLIENT_MANAGER') || roles.includes('ADMIN');
}
