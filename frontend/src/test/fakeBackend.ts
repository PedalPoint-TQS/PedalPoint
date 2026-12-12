import type { Bike, Booking, Charge, Hub, Trip } from '../api';
import { mockApi } from './utils';

type Reply = { status: number; body?: unknown };

/**
 * A small in-memory backend for the bookings and trips pages: GET answers come from the state
 * (lists in the order the test gave, never re-sorted),
 * POST/DELETE change it. `override` answers a request first (to simulate errors); return
 * undefined to fall through to the default behaviour.
 */
export function fakeBackend(options: {
  hubs: Hub[];
  bikes: Record<number, Bike[]>;
  bookings?: Booking[];
  trips?: Trip[];
  charges?: Charge[];
  now?: string;
  override?: (method: string, url: string, body: unknown) => Reply | undefined;
}) {
  const state = {
    // copies, so a test never changes the fixtures of another test
    bookings: (options.bookings ?? []).map((b) => ({ ...b })),
    trips: (options.trips ?? []).map((t) => ({ ...t })),
    now: options.now ?? '2026-12-07T09:00:00Z',
  };
  const fetchMock = mockApi((url, init) => {
    const method = init.method ?? 'GET';
    const body: unknown = init.body ? JSON.parse(String(init.body)) : undefined;
    const overridden = options.override?.(method, url, body);
    if (overridden) return overridden;

    if (method === 'GET' && url === '/api/hubs') return { status: 200, body: options.hubs };
    const bikesOfHub = url.match(/^\/api\/hubs\/(\d+)\/bikes$/);
    if (method === 'GET' && bikesOfHub) {
      return { status: 200, body: options.bikes[Number(bikesOfHub[1])] ?? [] };
    }
    if (url === '/api/bookings' && method === 'GET') return { status: 200, body: state.bookings };
    if (url === '/api/bookings' && method === 'POST') {
      const b = body as {
        hubId: number;
        bikeType: Booking['bikeType'];
        startAt: string;
        endAt: string;
      };
      const hub = options.hubs.find((h) => h.id === b.hubId)!;
      const booking: Booking = {
        id: 100 + state.bookings.length,
        hub: hub.name,
        bikeType: b.bikeType,
        startAt: b.startAt,
        endAt: b.endAt,
        status: 'CONFIRMED',
        assignedBike: null,
      };
      state.bookings.push(booking);
      return { status: 201, body: booking };
    }
    const bookingId = url.match(/^\/api\/bookings\/(\d+)$/);
    if (bookingId && method === 'DELETE') {
      const booking = state.bookings.find((b) => b.id === Number(bookingId[1]))!;
      booking.status = 'CANCELLED';
      return { status: 200, body: booking };
    }
    // in the order the test gave: the ordering is the real backend's job (TripServiceTest, TripApiIT)
    if (url === '/api/trips' && method === 'GET') return { status: 200, body: state.trips };
    // the same for the charges (ChargeServiceTest)
    if (url === '/api/me/charges' && method === 'GET') {
      return { status: 200, body: options.charges ?? [] };
    }
    if (url === '/api/trips' && method === 'POST') {
      const { bikeCode } = body as { bikeCode: string };
      const hubId = Number(
        Object.entries(options.bikes).find(([, bikes]) =>
          bikes.some((bike) => bike.code === bikeCode),
        )![0],
      );
      const trip: Trip = {
        id: 1 + state.trips.length,
        bikeCode,
        startHub: options.hubs.find((h) => h.id === hubId)!.name,
        startedAt: state.now,
        endHub: null,
        endedAt: null,
        status: 'ACTIVE',
      };
      state.trips.push(trip);
      return { status: 201, body: trip };
    }
    return { status: 404 };
  });
  return { fetchMock, state };
}

/** The requests made with this method and URL, with their JSON bodies. */
export function requests(fetchMock: ReturnType<typeof mockApi>, method: string, url: string) {
  return fetchMock.mock.calls
    .filter(([u, init]) => String(u) === url && (init?.method ?? 'GET') === method)
    .map(([, init]) => (init?.body ? JSON.parse(String(init.body)) : undefined));
}
