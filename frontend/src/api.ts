// Calls to the PedalPoint backend. Paths are relative: Vite (dev) and Nginx (production) proxy /api.

export type BikeType = 'E_BIKE' | 'CARGO_E_BIKE';

export interface Hub {
  id: number;
  name: string;
  capacity: number;
}

export interface Bike {
  id: number;
  code: string;
  type: BikeType;
  batteryLevel: number;
}

interface TokenResponse {
  accessToken: string;
  tokenType: string;
  expiresIn: number;
}

/**
 * A response with an error status. `status` lets the pages react to 401 and 404; `problem` is the
 * backend's problem detail (RFC 9457) when the response has one.
 */
export class ApiError extends Error {
  readonly status: number;
  readonly problem?: Problem;

  constructor(status: number, message: string, problem?: Problem) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.problem = problem;
  }
}

export interface Problem {
  detail?: string;
  /** Set by POST /api/trips/{id}/end when the hub is full. */
  suggestedHub?: string | null;
}

async function readProblem(response: Response): Promise<Problem | undefined> {
  try {
    const body: unknown = await response.json();
    return body && typeof body === 'object' ? (body as Problem) : undefined;
  } catch {
    return undefined;
  }
}

/**
 * The message to show for a failed action: the backend's `detail` for 400 and 409 (it is written
 * for the user, e.g. "You already have an active booking or trip"), otherwise `generic`.
 */
export function errorMessage(e: unknown, generic: string): string {
  if (e instanceof ApiError && (e.status === 400 || e.status === 409) && e.problem?.detail) {
    return e.problem.detail;
  }
  return generic;
}

async function request<T>(path: string, init: RequestInit = {}, token?: string | null): Promise<T> {
  const headers = new Headers(init.headers);
  headers.set('Accept', 'application/json');
  if (token) {
    headers.set('Authorization', `Bearer ${token}`);
  }
  const response = await fetch(path, { ...init, headers });
  if (!response.ok) {
    throw new ApiError(
      response.status,
      `${init.method ?? 'GET'} ${path} failed (${response.status})`,
      await readProblem(response),
    );
  }
  return (await response.json()) as T;
}

/** POST /api/auth/login. Returns the access token. */
export async function login(email: string, password: string): Promise<string> {
  const body = await request<TokenResponse>('/api/auth/login', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email, password }),
  });
  return body.accessToken;
}

export type UserProfile = 'STUDENT' | 'STAFF';

/** POST /api/auth/register: 201 on success, 400 invalid data, 409 email already registered. */
export async function register(
  email: string,
  password: string,
  profile: UserProfile,
): Promise<void> {
  await request<unknown>('/api/auth/register', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email, password, profile }),
  });
}

/** GET /api/hubs */
export function getHubs(token: string | null): Promise<Hub[]> {
  return request<Hub[]>('/api/hubs', {}, token);
}

/** GET /api/hubs/{hubId}/bikes: only the e-bikes the backend considers available. */
export function getAvailableBikes(hubId: string | number, token: string | null): Promise<Bike[]> {
  return request<Bike[]>(`/api/hubs/${encodeURIComponent(String(hubId))}/bikes`, {}, token);
}

export type BookingStatus = 'CONFIRMED' | 'PICKED_UP' | 'EXPIRED' | 'CANCELLED';

export interface Booking {
  id: number;
  hub: string;
  bikeType: BikeType;
  startAt: string;
  endAt: string;
  status: BookingStatus;
  /** Null until 10 minutes before the start. */
  assignedBike: string | null;
}

export interface NewBooking {
  hubId: number;
  bikeType: BikeType;
  /** ISO 8601 instants, e.g. 2026-12-07T09:00:00.000Z */
  startAt: string;
  endAt: string;
}

export type TripStatus = 'ACTIVE' | 'ENDED';

export interface Trip {
  id: number;
  bikeCode: string;
  startHub: string;
  startedAt: string;
  /** Null while the trip is active. */
  endHub: string | null;
  endedAt: string | null;
  status: TripStatus;
}

function sendJson(method: string, body?: unknown): RequestInit {
  return body === undefined
    ? { method }
    : { method, headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) };
}

/** POST /api/bookings: 201 confirmed; 400 invalid period and 409 rejected, with the reason in `detail`. */
export function createBooking(booking: NewBooking, token: string | null): Promise<Booking> {
  return request<Booking>('/api/bookings', sendJson('POST', booking), token);
}

/** GET /api/bookings: the user's bookings, earliest first. */
export function getMyBookings(token: string | null): Promise<Booking[]> {
  return request<Booking[]>('/api/bookings', {}, token);
}

/** DELETE /api/bookings/{id}: only a CONFIRMED booking can be cancelled (409 otherwise). */
export function cancelBooking(id: number, token: string | null): Promise<Booking> {
  return request<Booking>(`/api/bookings/${id}`, sendJson('DELETE'), token);
}

/** POST /api/trips: unlocks the e-bike and starts a trip; 409 with the reason in `detail`. */
export function startTrip(bikeCode: string, token: string | null): Promise<Trip> {
  return request<Trip>('/api/trips', sendJson('POST', { bikeCode }), token);
}

/** GET /api/trips: the user's trips, the active one first, then the most recently ended. */
export function getMyTrips(token: string | null): Promise<Trip[]> {
  return request<Trip[]>('/api/trips', {}, token);
}

export type ChargeType = 'DEPOSIT' | 'OVERTIME';
export type ChargeStatus = 'HELD' | 'RELEASED' | 'CHARGED' | 'FAILED';

/** A charge of the logged-in user (GET /api/me/charges). */
export interface Charge {
  id: number;
  type: ChargeType;
  /** In euros, e.g. 20.00. */
  amount: number;
  status: ChargeStatus;
  /** Null for a refused deposit (no trip was started). */
  tripId: number | null;
  /** The minutes over the included time, for an OVERTIME charge. */
  overtimeMinutes: number | null;
  createdAt: string;
  releasedAt: string | null;
}

/** GET /api/me/charges: the user's charges, the most recent first. */
export function getMyCharges(token: string | null): Promise<Charge[]> {
  return request<Charge[]>('/api/me/charges', {}, token);
}

/**
 * POST /api/trips/{id}/end: the backend ends the trip at the hub where the e-bike is reported
 * LOCKED; 409 when it is not locked at a hub or the hub is full (`suggestedHub`).
 */
export function endTrip(id: number, token: string | null): Promise<Trip> {
  return request<Trip>(`/api/trips/${id}/end`, sendJson('POST'), token);
}

export type BikeState =
  'AVAILABLE' | 'RESERVED' | 'IN_USE' | 'CHARGING' | 'MAINTENANCE' | 'RETIRED';

/** An e-bike as the operator sees it (GET /api/operator/bikes). */
export interface FleetBike {
  id: number;
  code: string;
  type: BikeType;
  state: BikeState;
  batteryLevel: number;
  /** Null while the e-bike is in use (it is not parked at a hub). */
  hubId: number | null;
  hub: string | null;
}

export interface FleetFilter {
  hubId?: number;
  state?: BikeState;
}

export interface NewFleetBike {
  code: string;
  type: BikeType;
  hubId: number;
  batteryLevel: number;
}

/** GET /api/operator/bikes: the whole fleet, ordered by hub then code; OPERATOR or ADMIN (403 otherwise). */
export function getFleet(filter: FleetFilter, token: string | null): Promise<FleetBike[]> {
  const query = new URLSearchParams();
  if (filter.hubId !== undefined) query.set('hubId', String(filter.hubId));
  if (filter.state) query.set('state', filter.state);
  const search = query.toString();
  return request<FleetBike[]>(`/api/operator/bikes${search ? `?${search}` : ''}`, {}, token);
}

/** POST /api/operator/bikes: 201; 400 invalid data, 404 unknown hub, 409 code exists or hub full. */
export function registerBike(bike: NewFleetBike, token: string | null): Promise<FleetBike> {
  return request<FleetBike>('/api/operator/bikes', sendJson('POST', bike), token);
}

/** POST /api/operator/bikes/{id}/retire: 409 when it is reserved, in use or already retired. */
export function retireBike(id: number, token: string | null): Promise<FleetBike> {
  return request<FleetBike>(`/api/operator/bikes/${id}/retire`, sendJson('POST'), token);
}

/** POST /api/operator/bikes/{id}/reactivate: 409 when it is not retired or its hub is full. */
export function reactivateBike(id: number, token: string | null): Promise<FleetBike> {
  return request<FleetBike>(`/api/operator/bikes/${id}/reactivate`, sendJson('POST'), token);
}

export type TicketType = 'REPAIR' | 'BATTERY_SWAP';
export type TicketSeverity = 'CRITICAL' | 'NORMAL';
export type TicketStatus = 'OPEN' | 'CLOSED';

/** A maintenance ticket (GET /api/operator/tickets, GET /api/technician/tickets). */
export interface Ticket {
  id: number;
  bikeId: number;
  bikeCode: string;
  /** Null while the e-bike is not parked at a hub. */
  hub: string | null;
  type: TicketType;
  severity: TicketSeverity;
  description: string | null;
  status: TicketStatus;
  openedAt: string;
  slaDeadline: string;
  technicianEmail: string | null;
  closedAt: string | null;
  /** Open past its deadline, or closed late. */
  outOfSla: boolean;
  /** Closed after its deadline. */
  slaBreached: boolean;
}

export interface NewTicket {
  bikeCode: string;
  type: TicketType;
  severity: TicketSeverity;
  description?: string;
}

/** GET /api/operator/tickets: critical first, then the nearest deadline; OPERATOR or ADMIN. */
export function getTickets(status: TicketStatus, token: string | null): Promise<Ticket[]> {
  return request<Ticket[]>(`/api/operator/tickets?status=${status}`, {}, token);
}

/** POST /api/operator/tickets: 201; 400 invalid data, 404 unknown e-bike, 409 e-bike reserved, in use or retired. */
export function openTicket(ticket: NewTicket, token: string | null): Promise<Ticket> {
  return request<Ticket>('/api/operator/tickets', sendJson('POST', ticket), token);
}

/** PUT /api/operator/tickets/{id}/technician: 404 unknown ticket or account, 409 not a technician or closed. */
export function assignTicket(
  id: number,
  technicianEmail: string,
  token: string | null,
): Promise<Ticket> {
  return request<Ticket>(
    `/api/operator/tickets/${id}/technician`,
    sendJson('PUT', { technicianEmail }),
    token,
  );
}

/** GET /api/technician/tickets: the open tickets of the logged-in technician, critical first. */
export function getMyTickets(token: string | null): Promise<Ticket[]> {
  return request<Ticket[]>('/api/technician/tickets', {}, token);
}

/** POST /api/technician/tickets/{id}/close: 403 not assigned to me, 409 already closed. */
export function closeTicket(id: number, token: string | null): Promise<Ticket> {
  return request<Ticket>(`/api/technician/tickets/${id}/close`, sendJson('POST'), token);
}

/** The rules of use (GET/PUT /api/client/usage-rules); every field is required on PUT. */
export interface UsageRules {
  maxTripDurationMinutes: number;
  maxBookingAdvanceDays: number;
  bookingGraceMinutes: number;
  minBatteryToUse: number;
  maxActiveBookings: number;
}

/** GET /api/client/usage-rules: the rules in force; CLIENT_MANAGER or ADMIN (403 otherwise). */
export function getUsageRules(token: string | null): Promise<UsageRules> {
  return request<UsageRules>('/api/client/usage-rules', {}, token);
}

/** PUT /api/client/usage-rules: 200 with the rules now in force; 400 with the reason in `detail`. */
export function updateUsageRules(rules: UsageRules, token: string | null): Promise<UsageRules> {
  return request<UsageRules>('/api/client/usage-rules', sendJson('PUT', rules), token);
}

/** PUT /api/client/hubs/{id}/capacity (PDP-477): 400 not above 0, 404 unknown hub, 409 below its e-bikes. */
export function updateHubCapacity(
  id: number,
  capacity: number,
  token: string | null,
): Promise<Hub> {
  return request<Hub>(`/api/client/hubs/${id}/capacity`, sendJson('PUT', { capacity }), token);
}

export interface DayTrips {
  /** YYYY-MM-DD */
  date: string;
  count: number;
}

/** The business KPIs of a period (GET /api/client/kpis). Rates are fractions from 0 to 1. */
export interface Kpis {
  /** Null without time in service in the period. */
  utilizationRate: number | null;
  availabilityRate: number | null;
  availabilityTarget: number;
  tripsPerDay: DayTrips[];
  /** Null when no ticket was closed in the period. */
  meanTimeToRepairHours: number | null;
}

/** GET /api/client/kpis: `from` and `to` are YYYY-MM-DD, both included; 400 with the reason in `detail`. */
export function getKpis(from: string, to: string, token: string | null): Promise<Kpis> {
  const query = new URLSearchParams({ from, to });
  return request<Kpis>(`/api/client/kpis?${query.toString()}`, {}, token);
}

/** The technical metrics (GET /api/client/metrics, PDP-465); null when there is no measure yet. */
export interface Metrics {
  apiLatencyP95Ms: number | null;
  /** Fraction of the API responses that are errors, from 0 to 1. */
  errorRate: number | null;
  telemetryLagP95Seconds: number | null;
}

/** GET /api/client/metrics (PDP-465). */
export function getMetrics(token: string | null): Promise<Metrics> {
  return request<Metrics>('/api/client/metrics', {}, token);
}
