import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import type { Booking, Trip } from '../api';
import { fakeBackend, requests } from '../test/fakeBackend';
import { formatDateTime } from '../format';
import { renderApp } from '../test/utils';

// PDP-48: book an e-bike, unlock it, end the trip and see it all in "My activity"

const HUBS = [
  { id: 1, name: 'Residências', capacity: 10 },
  { id: 2, name: 'Biblioteca', capacity: 8 },
];
const BIKES = { 1: [{ id: 11, code: 'EB-001', type: 'E_BIKE' as const, batteryLevel: 90 }] };
const ALREADY_ACTIVE = 'You already have an active booking or trip';

/** Tomorrow at hh:mm in the browser's time zone, as an <input type="datetime-local"> value. */
function tomorrowAt(hhmm: string): string {
  const d = new Date();
  d.setDate(d.getDate() + 1);
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${hhmm}`;
}

async function book(type: 'E_BIKE' | 'CARGO_E_BIKE', start: string, end: string) {
  const form = await screen.findByRole('form', {
    name: type === 'E_BIKE' ? 'Book an e-bike' : 'Book a cargo e-bike',
  });
  if (start) fireEvent.change(within(form).getByLabelText('Start'), { target: { value: start } });
  if (end) fireEvent.change(within(form).getByLabelText('End'), { target: { value: end } });
  await userEvent.setup().click(within(form).getByRole('button', { name: /^Book/ }));
  return form;
}

const confirmedBooking: Booking = {
  id: 7,
  hub: 'Biblioteca',
  bikeType: 'E_BIKE',
  startAt: '2026-12-08T09:00:00Z',
  endAt: '2026-12-08T10:00:00Z',
  status: 'CONFIRMED',
  assignedBike: null,
};

describe('Scenario: Book an e-bike from a hub page', () => {
  it('books an E_BIKE at Residências for tomorrow 09:00-10:00 and shows it as CONFIRMED in My activity', async () => {
    const { fetchMock } = fakeBackend({ hubs: HUBS, bikes: BIKES });
    renderApp('/hubs/1', 'jwt-123');
    expect(await screen.findByRole('heading', { name: 'Residências' })).toBeInTheDocument();

    await book('E_BIKE', tomorrowAt('09:00'), tomorrowAt('10:00'));

    expect(await screen.findByRole('heading', { name: 'My activity' })).toBeInTheDocument();
    expect(screen.getByText('E-bike booked.')).toHaveAttribute('role', 'status');
    expect(document.activeElement).toHaveAttribute('id', 'activity-message');
    // the message is cleared from the history, so a reload of /activity does not show it again
    await waitFor(() =>
      expect(screen.getByTestId('location')).toHaveAttribute('data-state', 'null'),
    );
    expect(screen.getByTestId('location')).toHaveAttribute('data-path', '/activity');
    expect(screen.getByText('E-bike booked.')).toHaveAttribute('role', 'status');
    const booking = await screen.findByTestId('booking-100');
    expect(booking).toHaveTextContent('E-bike at Residências');
    expect(within(booking).getByTestId('booking-status-100')).toHaveAttribute(
      'data-status',
      'CONFIRMED',
    );
    expect(within(booking).getByTestId('booking-status-100')).toHaveTextContent('Confirmed');
    expect(
      within(screen.getByRole('region', { name: 'Upcoming bookings' })).getByTestId('booking-100'),
    ).toBe(booking);
    expect(requests(fetchMock, 'POST', '/api/bookings')).toEqual([
      {
        hubId: 1,
        bikeType: 'E_BIKE',
        startAt: new Date(tomorrowAt('09:00')).toISOString(),
        endAt: new Date(tomorrowAt('10:00')).toISOString(),
      },
    ]);
  });

  it('offers a booking form for each e-bike type, also when none is available now', async () => {
    fakeBackend({ hubs: HUBS, bikes: {} });
    renderApp('/hubs/2', 'jwt-123');

    expect(await screen.findByRole('form', { name: 'Book an e-bike' })).toBeInTheDocument();
    expect(screen.getByRole('form', { name: 'Book a cargo e-bike' })).toBeInTheDocument();
  });

  it('groups Start and End under the e-bike type, for screen readers', async () => {
    fakeBackend({ hubs: HUBS, bikes: BIKES });
    renderApp('/hubs/1', 'jwt-123');

    const group = await screen.findByRole('group', { name: 'Book a cargo e-bike' });
    expect(within(group).getByLabelText('Start')).toHaveAttribute('id', 'book-start-CARGO_E_BIKE');
    expect(within(group).getByLabelText('End')).toHaveAttribute('id', 'book-end-CARGO_E_BIKE');
  });

  it('offers no booking form when the hub cannot be loaded or the id is not a number', async () => {
    fakeBackend({
      hubs: HUBS,
      bikes: BIKES,
      override: (_method, url) => (url === '/api/hubs/abc/bikes' ? { status: 400 } : undefined),
    });
    renderApp('/hubs/abc', 'jwt-123');

    expect(await screen.findByRole('alert')).toHaveTextContent('Could not load the e-bikes.');
    expect(screen.queryByRole('form')).not.toBeInTheDocument();
  });

  it.each([
    ['no start', '', tomorrowAt('10:00'), 'Choose a start and an end'],
    ['no end', tomorrowAt('09:00'), '', 'Choose a start and an end'],
    [
      'an end before the start',
      tomorrowAt('10:00'),
      tomorrowAt('09:00'),
      'The end must be after the start',
    ],
    [
      'an end equal to the start',
      tomorrowAt('09:00'),
      tomorrowAt('09:00'),
      'The end must be after the start',
    ],
  ])('does not call the API with %s', async (_case, start, end, message) => {
    const { fetchMock } = fakeBackend({ hubs: HUBS, bikes: BIKES });
    renderApp('/hubs/1', 'jwt-123');

    const form = await book('E_BIKE', start, end);

    expect(within(form).getByRole('alert')).toHaveTextContent(message);
    expect(within(form).getByRole('alert')).toHaveAttribute('id', 'book-error-E_BIKE');
    expect(document.activeElement).toBe(within(form).getByRole('alert'));
    expect(requests(fetchMock, 'POST', '/api/bookings')).toHaveLength(0);
  });
});

describe('Scenario: The booking is rejected', () => {
  it('shows "You already have an active booking or trip" and stays on the hub page', async () => {
    fakeBackend({
      hubs: HUBS,
      bikes: BIKES,
      bookings: [confirmedBooking],
      override: (method, url) =>
        method === 'POST' && url === '/api/bookings'
          ? { status: 409, body: { status: 409, detail: ALREADY_ACTIVE } }
          : undefined,
    });
    renderApp('/hubs/1', 'jwt-123');

    const form = await book('E_BIKE', tomorrowAt('11:00'), tomorrowAt('12:00'));

    expect(await within(form).findByRole('alert')).toHaveTextContent(ALREADY_ACTIVE);
    expect(screen.getByRole('heading', { name: 'Residências' })).toBeInTheDocument();
    expect(within(form).getByRole('button', { name: /^Book/ })).toBeEnabled();
  });

  it.each([
    [
      400,
      { detail: 'The booking must start in the future' },
      'The booking must start in the future',
    ],
    [500, { detail: 'stack trace' }, 'Could not book the e-bike. Please try again.'],
    [404, { detail: 'Hub 9 not found' }, 'Could not book the e-bike. Please try again.'],
    [409, undefined, 'Could not book the e-bike. Please try again.'],
  ])('shows the backend detail only for 400 and 409 (HTTP %i)', async (status, body, message) => {
    fakeBackend({
      hubs: HUBS,
      bikes: BIKES,
      override: (method, url) =>
        method === 'POST' && url === '/api/bookings' ? { status, body } : undefined,
    });
    renderApp('/hubs/1', 'jwt-123');

    const form = await book('E_BIKE', tomorrowAt('09:00'), tomorrowAt('10:00'));

    expect(await within(form).findByRole('alert')).toHaveTextContent(message);
  });

  it('shows the reason when an unlock is rejected', async () => {
    fakeBackend({
      hubs: HUBS,
      bikes: BIKES,
      override: (method, url) =>
        method === 'POST' && url === '/api/trips'
          ? { status: 409, body: { detail: ALREADY_ACTIVE } }
          : undefined,
    });
    renderApp('/hubs/1', 'jwt-123');

    await userEvent.setup().click(await screen.findByRole('button', { name: 'Unlock EB-001' }));

    expect(await screen.findByRole('alert')).toHaveTextContent(ALREADY_ACTIVE);
    expect(screen.getByRole('alert')).toHaveAttribute('id', 'unlock-error');
    expect(document.activeElement).toBe(screen.getByRole('alert'));
    expect(screen.getByRole('button', { name: 'Unlock EB-001' })).toBeEnabled();
  });

  it('shows a generic message when an unlock fails for another reason', async () => {
    fakeBackend({
      hubs: HUBS,
      bikes: BIKES,
      override: (method, url) =>
        method === 'POST' && url === '/api/trips' ? { status: 503 } : undefined,
    });
    renderApp('/hubs/1', 'jwt-123');

    await userEvent.setup().click(await screen.findByRole('button', { name: 'Unlock EB-001' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('Could not unlock the e-bike');
  });
});

describe('Scenario: Start and end a trip', () => {
  it('unlocks EB-001, ends the trip at Biblioteca and shows it as ended with its duration', async () => {
    const backend = fakeBackend({
      hubs: HUBS,
      bikes: BIKES,
      now: '2026-12-07T09:00:00Z',
      override: (method, url) => {
        if (method !== 'POST' || url !== '/api/trips/1/end') return undefined;
        // the e-bike was locked at Biblioteca 20 minutes later
        Object.assign(backend.state.trips[0], {
          status: 'ENDED',
          endHub: 'Biblioteca',
          endedAt: '2026-12-07T09:20:00Z',
        });
        return { status: 200, body: backend.state.trips[0] };
      },
    });
    renderApp('/hubs/1', 'jwt-123');
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: 'Unlock EB-001' }));

    expect(await screen.findByRole('heading', { name: 'My activity' })).toBeInTheDocument();
    expect(screen.getByText('Trip started on EB-001.')).toHaveAttribute('role', 'status');
    const current = await screen.findByTestId('trip-1');
    expect(current).toHaveTextContent('EB-001 from Residências');
    expect(requests(backend.fetchMock, 'POST', '/api/trips')).toEqual([{ bikeCode: 'EB-001' }]);

    await user.click(screen.getByRole('button', { name: 'End trip on EB-001' }));

    expect(await screen.findByText('Trip ended at Biblioteca.')).toBeInTheDocument();
    expect(document.activeElement).toHaveAttribute('id', 'activity-message');
    expect(await screen.findByText('You have no active trip.')).toBeInTheDocument();
    const past = within(screen.getByRole('region', { name: 'Past trips' })).getByTestId('trip-1');
    expect(past).toHaveTextContent('EB-001: Residências → Biblioteca');
    expect(within(past).getByTestId('trip-duration-1')).toHaveTextContent('20 min');
  });

  const pastTrip = (id: number, startedAt: string, endedAt: string): Trip => ({
    id,
    bikeCode: `EB-00${id}`,
    startHub: 'Biblioteca',
    startedAt,
    endHub: 'Residências',
    endedAt,
    status: 'ENDED',
  });
  const older = pastTrip(3, '2026-12-06T08:00:00Z', '2026-12-06T09:05:00Z');
  const newer = pastTrip(4, '2026-12-06T12:00:00Z', '2026-12-06T12:45:00Z');

  it.each([
    ['newest first', [newer, older], ['trip-4', 'trip-3']],
    ['oldest first', [older, newer], ['trip-3', 'trip-4']],
  ])(
    'lists past trips in the order of the API (%s), with their duration',
    async (_case, trips, order) => {
      fakeBackend({ hubs: HUBS, bikes: BIKES, trips });
      renderApp('/activity', 'jwt-123');

      await screen.findByTestId('trip-4');
      const items = within(screen.getByRole('region', { name: 'Past trips' })).getAllByRole(
        'listitem',
      );
      expect(items.map((li) => li.getAttribute('data-testid'))).toEqual(order);
      expect(screen.getByTestId('trip-duration-4')).toHaveTextContent('45 min');
      expect(screen.getByTestId('trip-duration-3')).toHaveTextContent('1 h 05 min');
      expect(screen.getByText('You have no active trip.')).toBeInTheDocument();
    },
  );

  it('shows every active trip, each with its own End trip action', async () => {
    const active = (id: number, code: string): Trip => ({
      id,
      bikeCode: code,
      startHub: 'Residências',
      startedAt: '2026-12-07T09:00:00Z',
      endHub: null,
      endedAt: null,
      status: 'ACTIVE',
    });
    const backend = fakeBackend({
      hubs: HUBS,
      bikes: BIKES,
      trips: [active(5, 'EB-001'), active(6, 'EB-002')],
      override: (method, url) => {
        if (method !== 'POST' || url !== '/api/trips/6/end') return undefined;
        Object.assign(backend.state.trips[1], {
          status: 'ENDED',
          endHub: 'Biblioteca',
          endedAt: '2026-12-07T09:30:00Z',
        });
        return { status: 200, body: backend.state.trips[1] };
      },
    });
    renderApp('/activity', 'jwt-123');

    const current = await screen.findByRole('region', { name: 'Current trips' });
    expect(await within(current).findAllByRole('listitem')).toHaveLength(2);
    await userEvent.setup().click(screen.getByRole('button', { name: 'End trip on EB-002' }));

    expect(await screen.findByText('Trip ended at Biblioteca.')).toBeInTheDocument();
    expect(requests(backend.fetchMock, 'POST', '/api/trips/6/end')).toHaveLength(1);
    expect(requests(backend.fetchMock, 'POST', '/api/trips/5/end')).toHaveLength(0);
    await waitFor(() => expect(within(current).getAllByRole('listitem')).toHaveLength(1));
    expect(within(current).getByTestId('trip-5')).toHaveTextContent('EB-001');
    expect(
      within(screen.getByRole('region', { name: 'Past trips' })).getByTestId('trip-6'),
    ).toHaveTextContent('30 min');
  });

  it('shows an ended trip without an end time without a duration', async () => {
    const odd: Trip = { ...older, endedAt: null };
    fakeBackend({ hubs: HUBS, bikes: BIKES, trips: [odd] });
    renderApp('/activity', 'jwt-123');

    expect(await screen.findByTestId('trip-3')).toHaveTextContent(
      'EB-003: Biblioteca → Residências',
    );
    expect(screen.queryByTestId('trip-duration-3')).not.toBeInTheDocument();
  });

  it.each([
    [
      { detail: 'Lock the e-bike at a hub to end the trip' },
      'Lock the e-bike at a hub to end the trip',
    ],
    [
      { detail: 'This hub is full', suggestedHub: 'Biblioteca' },
      'This hub is full. Nearest hub with free docks: Biblioteca.',
    ],
  ])('keeps the trip active and explains why it could not end (%o)', async (problem, message) => {
    const active: Trip = {
      id: 5,
      bikeCode: 'EB-001',
      startHub: 'Residências',
      startedAt: '2026-12-07T09:00:00Z',
      endHub: null,
      endedAt: null,
      status: 'ACTIVE',
    };
    fakeBackend({
      hubs: HUBS,
      bikes: BIKES,
      trips: [active],
      override: (method, url) =>
        method === 'POST' && url === '/api/trips/5/end'
          ? { status: 409, body: problem }
          : undefined,
    });
    renderApp('/activity', 'jwt-123');

    await userEvent
      .setup()
      .click(await screen.findByRole('button', { name: 'End trip on EB-001' }));

    expect(await screen.findByRole('alert')).toHaveTextContent(message);
    expect(screen.getByRole('alert')).toHaveAttribute('id', 'activity-error');
    expect(document.activeElement).toBe(screen.getByRole('alert'));
    expect(screen.getByTestId('trip-5')).toHaveTextContent('EB-001 from Residências');
    expect(screen.getByRole('button', { name: 'End trip on EB-001' })).toBeEnabled();
  });
});

describe('My activity: bookings', () => {
  it('shows confirmed bookings as upcoming (earliest first) and the others as past (latest first)', async () => {
    const booking = (id: number, day: number, status: Booking['status']): Booking => ({
      ...confirmedBooking,
      id,
      startAt: `2026-12-${String(day).padStart(2, '0')}T09:00:00Z`,
      endAt: `2026-12-${String(day).padStart(2, '0')}T10:00:00Z`,
      status,
    });
    // the API order: earliest first
    fakeBackend({
      hubs: HUBS,
      bikes: BIKES,
      bookings: [
        booking(1, 1, 'EXPIRED'),
        booking(2, 2, 'PICKED_UP'),
        booking(3, 3, 'CANCELLED'),
        booking(4, 10, 'CONFIRMED'),
        booking(5, 11, 'CONFIRMED'),
      ],
    });
    renderApp('/activity', 'jwt-123');

    const ids = (region: string) =>
      within(screen.getByRole('region', { name: region }))
        .getAllByRole('listitem')
        .map((li) => li.getAttribute('data-testid'));
    await screen.findByTestId('booking-5');
    expect(ids('Upcoming bookings')).toEqual(['booking-4', 'booking-5']);
    expect(ids('Past bookings')).toEqual(['booking-3', 'booking-2', 'booking-1']);
    expect(
      within(screen.getByRole('region', { name: 'Past bookings' })).queryByRole('button'),
    ).not.toBeInTheDocument();
  });

  it('names each Cancel action with the hub and the start, so two bookings at a hub differ', async () => {
    const later: Booking = {
      ...confirmedBooking,
      id: 9,
      startAt: '2026-12-09T09:00:00Z',
      endAt: '2026-12-09T10:00:00Z',
    };
    fakeBackend({ hubs: HUBS, bikes: BIKES, bookings: [confirmedBooking, later] });
    renderApp('/activity', 'jwt-123');

    expect(
      await screen.findByRole('button', {
        name: `Cancel the booking at Biblioteca on ${formatDateTime('2026-12-08T09:00:00Z')}`,
      }),
    ).toHaveAttribute('id', 'cancel-booking-7');
    expect(
      screen.getByRole('button', {
        name: `Cancel the booking at Biblioteca on ${formatDateTime('2026-12-09T09:00:00Z')}`,
      }),
    ).toHaveAttribute('id', 'cancel-booking-9');
  });

  it('cancels a confirmed booking; other statuses have no Cancel action', async () => {
    const expired: Booking = { ...confirmedBooking, id: 8, status: 'EXPIRED' };
    const { fetchMock } = fakeBackend({
      hubs: HUBS,
      bikes: BIKES,
      bookings: [confirmedBooking, expired],
    });
    renderApp('/activity', 'jwt-123');

    expect(await screen.findByTestId('booking-status-8')).toHaveTextContent('Expired');
    expect(within(screen.getByTestId('booking-8')).queryByRole('button')).not.toBeInTheDocument();

    await userEvent
      .setup()
      .click(screen.getByRole('button', { name: /^Cancel the booking at Biblioteca/ }));

    expect(await screen.findByText('Booking cancelled.')).toBeInTheDocument();
    expect(document.activeElement).toHaveAttribute('id', 'activity-message');
    await waitFor(() =>
      expect(
        within(screen.getByRole('region', { name: 'Past bookings' })).getByTestId('booking-7'),
      ).toBeInTheDocument(),
    );
    expect(await screen.findByText('Cancelled')).toBeInTheDocument();
    expect(
      fetchMock.mock.calls.some(([u, i]) => u === '/api/bookings/7' && i?.method === 'DELETE'),
    ).toBe(true);
    expect(within(screen.getByTestId('booking-7')).queryByRole('button')).not.toBeInTheDocument();
  });

  it('shows the reason when a booking can no longer be cancelled', async () => {
    fakeBackend({
      hubs: HUBS,
      bikes: BIKES,
      bookings: [confirmedBooking],
      override: (method, url) =>
        method === 'DELETE' && url === '/api/bookings/7'
          ? { status: 409, body: { detail: 'This booking is no longer confirmed' } }
          : undefined,
    });
    renderApp('/activity', 'jwt-123');

    await userEvent
      .setup()
      .click(await screen.findByRole('button', { name: /^Cancel the booking at Biblioteca/ }));

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'This booking is no longer confirmed',
    );
  });

  it('says when there is nothing yet', async () => {
    fakeBackend({ hubs: HUBS, bikes: BIKES });
    renderApp('/activity', 'jwt-123');

    expect(await screen.findByText('You have no active trip.')).toBeInTheDocument();
    expect(await screen.findByText('You have no upcoming bookings.')).toBeInTheDocument();
    expect(screen.getByText('You have no past bookings.')).toBeInTheDocument();
    expect(screen.getByText('You have no past trips.')).toBeInTheDocument();
  });

  it('is reached from the header link', async () => {
    fakeBackend({ hubs: HUBS, bikes: BIKES });
    renderApp('/hubs', 'jwt-123');

    await userEvent.setup().click(await screen.findByRole('link', { name: 'My activity' }));

    expect(await screen.findByRole('heading', { name: 'My activity' })).toBeInTheDocument();
  });

  it('logs out when an action gets 401 (expired token)', async () => {
    fakeBackend({
      hubs: HUBS,
      bikes: BIKES,
      bookings: [confirmedBooking],
      override: (method) => (method === 'DELETE' ? { status: 401 } : undefined),
    });
    renderApp('/activity', 'jwt-123');

    await userEvent
      .setup()
      .click(await screen.findByRole('button', { name: /^Cancel the booking at Biblioteca/ }));

    expect(await screen.findByRole('heading', { name: 'Log in' })).toBeInTheDocument();
    expect(sessionStorage.getItem('pedalpoint.token')).toBeNull();
  });
});
