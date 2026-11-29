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

/** A response with an error status. `status` lets the pages react to 401 and 404. */
export class ApiError extends Error {
  readonly status: number;

  constructor(status: number, message: string) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
  }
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
