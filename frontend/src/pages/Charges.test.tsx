import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import type { Charge, Trip } from '../api';
import { formatDateTime } from '../format';
import { fakeBackend, requests } from '../test/fakeBackend';
import { authHeader, renderApp } from '../test/utils';

// PDP-469: the user's charges in "My activity" (GET /api/me/charges)

const HUBS = [{ id: 1, name: 'Residências', capacity: 10 }];
const TRIPS: Trip[] = [
  {
    id: 12,
    bikeCode: 'EB-001',
    startHub: 'Residências',
    startedAt: '2026-12-07T09:00:00Z',
    endHub: 'Residências',
    endedAt: '2026-12-07T09:55:00Z',
    status: 'ENDED',
  },
];

function charge(overrides: Partial<Charge>): Charge {
  return {
    id: 1,
    type: 'DEPOSIT',
    amount: 20,
    status: 'RELEASED',
    tripId: 12,
    overtimeMinutes: null,
    createdAt: '2026-12-07T09:00:00Z',
    releasedAt: '2026-12-07T09:55:00Z',
    ...overrides,
  };
}

// in the backend's order: the most recent first
const CHARGES: Charge[] = [
  charge({
    id: 3,
    type: 'OVERTIME',
    amount: 1,
    status: 'CHARGED',
    overtimeMinutes: 10,
    createdAt: '2026-12-07T09:55:00Z',
    releasedAt: null,
  }),
  charge({ id: 2 }),
  charge({
    id: 1,
    status: 'FAILED',
    tripId: null,
    createdAt: '2026-12-06T18:00:00Z',
    releasedAt: null,
  }),
];

async function openCharges() {
  renderApp('/activity', 'jwt-123');
  return screen.findByRole('table', { name: 'Charges' });
}

function rowsOf(table: HTMLElement) {
  return within(table)
    .getAllByRole('row')
    .slice(1)
    .map((row) => [
      within(row).getByRole('rowheader').textContent,
      ...within(row)
        .getAllByRole('cell')
        .map((c) => c.textContent),
    ]);
}

describe('Charges in My activity', () => {
  it('lists date, type, amount, status and trip of each charge, in the order of the API, with my token', async () => {
    const { fetchMock } = fakeBackend({ hubs: HUBS, bikes: {}, trips: TRIPS, charges: CHARGES });
    const table = await openCharges();

    expect(rowsOf(table)).toEqual([
      [
        formatDateTime('2026-12-07T09:55:00Z'),
        'Overtime (10 min)',
        '€1.00',
        'Charged',
        `EB-001, ${formatDateTime('2026-12-07T09:00:00Z')}`,
      ],
      [
        formatDateTime('2026-12-07T09:00:00Z'),
        'Deposit',
        '€20.00',
        'Released',
        `EB-001, ${formatDateTime('2026-12-07T09:00:00Z')}`,
      ],
      [formatDateTime('2026-12-06T18:00:00Z'), 'Deposit', '€20.00', 'Failed', 'No trip'],
    ]);
    const call = fetchMock.mock.calls.find(([url]) => url === '/api/me/charges')!;
    expect(authHeader(call[1])).toBe('Bearer jwt-123');
  });

  it('keeps the order of the API instead of sorting again', async () => {
    fakeBackend({ hubs: HUBS, bikes: {}, trips: TRIPS, charges: [...CHARGES].reverse() });
    const table = await openCharges();

    expect(
      within(table)
        .getAllByRole('row')
        .slice(1)
        .map((r) => r.dataset.testid),
    ).toEqual(['charge-1', 'charge-2', 'charge-3']);
  });

  it('names the trip by its id when it is not in the list of trips', async () => {
    fakeBackend({ hubs: HUBS, bikes: {}, trips: [], charges: [charge({ id: 5, tripId: 99 })] });
    const table = await openCharges();

    expect(within(table).getByTestId('charge-5')).toHaveTextContent('Trip 99');
  });

  it('shows a held deposit of the active trip as Held', async () => {
    fakeBackend({
      hubs: HUBS,
      bikes: {},
      trips: [{ ...TRIPS[0], status: 'ACTIVE', endHub: null, endedAt: null }],
      charges: [charge({ id: 6, status: 'HELD', releasedAt: null })],
    });
    await openCharges();

    expect(screen.getByTestId('charge-status-6')).toHaveTextContent('Held');
  });

  it('says so when there is no charge', async () => {
    fakeBackend({ hubs: HUBS, bikes: {} });
    renderApp('/activity', 'jwt-123');

    expect(await screen.findByText('You have no charges.')).toBeInTheDocument();
  });

  it('shows an error when the charges cannot be loaded, and the rest of the page', async () => {
    fakeBackend({
      hubs: HUBS,
      bikes: {},
      trips: TRIPS,
      override: (_method, url) => (url === '/api/me/charges' ? { status: 500 } : undefined),
    });
    renderApp('/activity', 'jwt-123');

    const section = screen.getByRole('region', { name: 'Charges' });
    expect(await within(section).findByRole('alert')).toHaveTextContent(
      'Could not load your charges.',
    );
    expect(await screen.findByTestId('trip-12')).toBeInTheDocument();
  });

  it('logs out on 401', async () => {
    fakeBackend({
      hubs: HUBS,
      bikes: {},
      override: (_method, url) => (url === '/api/me/charges' ? { status: 401 } : undefined),
    });
    renderApp('/activity', 'jwt-123');

    expect(await screen.findByRole('heading', { name: 'Log in' })).toBeInTheDocument();
    expect(sessionStorage.getItem('pedalpoint.token')).toBeNull();
  });

  it('loads the charges again after a trip ends: the deposit is released and the overtime appears', async () => {
    const charges = [charge({ id: 2, status: 'HELD', releasedAt: null })];
    const active: Trip = { ...TRIPS[0], status: 'ACTIVE', endHub: null, endedAt: null };
    const backend = fakeBackend({
      hubs: HUBS,
      bikes: {},
      trips: [active],
      charges,
      override: (method, url) => {
        if (method !== 'POST' || url !== '/api/trips/12/end') return undefined;
        Object.assign(backend.state.trips[0], TRIPS[0]);
        charges.splice(
          0,
          1,
          charge({
            id: 3,
            type: 'OVERTIME',
            amount: 1,
            status: 'CHARGED',
            overtimeMinutes: 10,
            createdAt: '2026-12-07T09:55:00Z',
          }),
          charge({ id: 2 }),
        );
        return { status: 200, body: backend.state.trips[0] };
      },
    });
    renderApp('/activity', 'jwt-123');
    expect(await screen.findByTestId('charge-status-2')).toHaveTextContent('Held');

    await userEvent.setup().click(screen.getByRole('button', { name: 'End trip on EB-001' }));

    expect(await screen.findByTestId('charge-3')).toHaveTextContent('Overtime (10 min)');
    expect(screen.getByTestId('charge-status-2')).toHaveTextContent('Released');
    expect(requests(backend.fetchMock, 'GET', '/api/me/charges')).toHaveLength(2);
  });
});
