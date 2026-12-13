import { useEffect, useRef, useState } from 'react';
import { useLocation, useNavigate } from 'react-router';
import {
  ApiError,
  cancelBooking,
  endTrip,
  errorMessage,
  getMyBookings,
  getMyCharges,
  getMyTrips,
  type Booking,
  type Charge,
  type Trip,
} from '../api';
import { typeName } from '../bikes';
import { formatDateTime, formatDuration, formatEuros } from '../format';
import { useApi, useApiAction, type Load } from '../useApi';

/** What other pages pass to /activity in the navigation state. */
export interface ActivityState {
  message?: string;
}

const END_FAILED = 'Could not end the trip. Please try again.';
const CANCEL_FAILED = 'Could not cancel the booking. Please try again.';

const STATUS_LABELS: Record<string, string> = {
  CONFIRMED: 'Confirmed',
  PICKED_UP: 'Picked up',
  EXPIRED: 'Expired',
  CANCELLED: 'Cancelled',
};

const CHARGE_TYPES: Record<string, string> = {
  DEPOSIT: 'Deposit',
  OVERTIME: 'Overtime',
};
const CHARGE_STATUSES: Record<string, string> = {
  HELD: 'Held',
  RELEASED: 'Released',
  CHARGED: 'Charged',
  FAILED: 'Failed',
};

/** "My activity": the active trips, the bookings, the past trips and the charges of the logged-in user. */
export function ActivityPage() {
  const location = useLocation();
  const navigate = useNavigate();
  const run = useApiAction();
  // bumped after an action, so the lists are loaded again
  const [version, setVersion] = useState(0);
  const trips = useApi(getMyTrips, [version]);
  const bookings = useApi(getMyBookings, [version]);
  // ending a trip releases the deposit and may charge overtime: loaded again with the trips
  const charges = useApi(getMyCharges, [version]);
  const [message, setMessage] = useState<string | null>(
    (location.state as ActivityState | null)?.message ?? null,
  );
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const messageRef = useRef<HTMLParagraphElement>(null);
  const errorRef = useRef<HTMLParagraphElement>(null);

  // the message came with the navigation: clear it from the history, so a reload does not show it again
  useEffect(() => {
    if ((location.state as ActivityState | null)?.message) {
      navigate(location.pathname, { replace: true, state: null });
    }
  }, [location.state, location.pathname, navigate]);

  // after an action (or arriving with a message), the focus goes to its result: the button that
  // was used may be gone when the lists are loaded again
  useEffect(() => {
    if (error) errorRef.current?.focus();
    else if (message) messageRef.current?.focus();
  }, [message, error]);

  async function act(call: () => Promise<string>, generic: string) {
    setError(null);
    setMessage(null);
    setBusy(true);
    try {
      setMessage(await call());
      setVersion((v) => v + 1);
    } catch (e) {
      setError(endTripMessage(e) ?? errorMessage(e, generic));
    } finally {
      setBusy(false);
    }
  }

  const endActiveTrip = (trip: Trip) =>
    act(async () => {
      const ended = await run((token) => endTrip(trip.id, token));
      return `Trip ended at ${ended.endHub}.`;
    }, END_FAILED);

  const cancel = (booking: Booking) =>
    act(async () => {
      await run((token) => cancelBooking(booking.id, token));
      return 'Booking cancelled.';
    }, CANCEL_FAILED);

  // the API returns the active trips first, then the most recently ended: that order is kept
  const activeTrips = trips.status === 'ok' ? trips.data.filter((t) => t.status === 'ACTIVE') : [];
  const pastTrips = trips.status === 'ok' ? trips.data.filter((t) => t.status === 'ENDED') : [];
  // the API returns the bookings earliest first: upcoming ones keep it, past ones are shown latest first
  const upcoming = bookings.status === 'ok' ? bookings.data.filter(isUpcoming) : [];
  const past =
    bookings.status === 'ok' ? bookings.data.filter((b) => !isUpcoming(b)).reverse() : [];

  return (
    <section aria-labelledby="activity-heading">
      <h1 id="activity-heading">My activity</h1>
      {message && (
        <p id="activity-message" role="status" className="success" tabIndex={-1} ref={messageRef}>
          {message}
        </p>
      )}
      {error && (
        <p id="activity-error" role="alert" className="error" tabIndex={-1} ref={errorRef}>
          {error}
        </p>
      )}

      <section className="card" aria-labelledby="active-trips-heading" id="active-trips">
        <h2 id="active-trips-heading">Current trips</h2>
        {trips.status === 'loading' && <p role="status">Loading trips…</p>}
        {trips.status === 'error' && (
          <p role="alert" className="error">
            Could not load your trips.
          </p>
        )}
        {trips.status === 'ok' && activeTrips.length === 0 && (
          <p id="no-active-trip" className="empty">
            You have no active trip.
          </p>
        )}
        {activeTrips.length > 0 && (
          <>
            <p className="muted">Lock the e-bike at a hub with free docks, then end the trip.</p>
            <ul id="active-trip-list" className="item-list">
              {activeTrips.map((trip) => (
                <li key={trip.id} data-testid={`trip-${trip.id}`}>
                  <strong>{trip.bikeCode}</strong> from {trip.startHub}, since{' '}
                  {formatDateTime(trip.startedAt)}{' '}
                  <button
                    type="button"
                    id={`end-trip-${trip.id}`}
                    aria-label={`End trip on ${trip.bikeCode}`}
                    disabled={busy}
                    onClick={() => endActiveTrip(trip)}
                  >
                    End trip
                  </button>
                </li>
              ))}
            </ul>
          </>
        )}
      </section>

      <BookingList
        id="upcoming-bookings"
        title="Upcoming bookings"
        empty="You have no upcoming bookings."
        bookings={bookings}
        shown={upcoming}
        busy={busy}
        onCancel={cancel}
      />
      <BookingList
        id="past-bookings"
        title="Past bookings"
        empty="You have no past bookings."
        bookings={bookings}
        shown={past}
        busy={busy}
        onCancel={cancel}
      />

      <section className="card" aria-labelledby="past-trips-heading">
        <h2 id="past-trips-heading">Past trips</h2>
        {trips.status === 'ok' && pastTrips.length === 0 && (
          <p id="no-past-trips" className="empty">
            You have no past trips.
          </p>
        )}
        {pastTrips.length > 0 && (
          <ul id="past-trip-list" className="item-list">
            {pastTrips.map((trip) => (
              <li key={trip.id} data-testid={`trip-${trip.id}`}>
                <strong>{trip.bikeCode}</strong>: {trip.startHub} → {trip.endHub ?? '?'}, started{' '}
                {formatDateTime(trip.startedAt)}
                {trip.endedAt && (
                  <>
                    , ended {formatDateTime(trip.endedAt)} ·{' '}
                    <span data-testid={`trip-duration-${trip.id}`}>
                      {formatDuration(trip.startedAt, trip.endedAt)}
                    </span>
                  </>
                )}
              </li>
            ))}
          </ul>
        )}
      </section>

      <ChargeList charges={charges} trips={trips.status === 'ok' ? trips.data : []} />
    </section>
  );
}

/** The user's charges in the order of the API (the most recent first), each with its trip. */
function ChargeList({ charges, trips }: { charges: Load<Charge[]>; trips: Trip[] }) {
  // the trip as the user knows it (e-bike and start); its id when it is not in the list
  function tripName(tripId: number | null): string {
    if (tripId === null) return 'No trip';
    const trip = trips.find((t) => t.id === tripId);
    return trip ? `${trip.bikeCode}, ${formatDateTime(trip.startedAt)}` : `Trip ${tripId}`;
  }

  return (
    <section className="card" aria-labelledby="charges-heading" id="charges">
      <h2 id="charges-heading">Charges</h2>
      {charges.status === 'loading' && <p role="status">Loading charges…</p>}
      {charges.status === 'error' && (
        <p role="alert" className="error">
          Could not load your charges.
        </p>
      )}
      {charges.status === 'ok' && charges.data.length === 0 && (
        <p id="no-charges" className="empty">
          You have no charges.
        </p>
      )}
      {charges.status === 'ok' && charges.data.length > 0 && (
        <div className="table-scroll" tabIndex={0}>
          <table id="charge-table" aria-labelledby="charges-heading">
            <caption className="muted">Most recent first</caption>
            <thead>
              <tr>
                <th scope="col">Date</th>
                <th scope="col">Type</th>
                <th scope="col">Amount</th>
                <th scope="col">Status</th>
                <th scope="col">Trip</th>
              </tr>
            </thead>
            <tbody>
              {charges.data.map((charge) => (
                <tr key={charge.id} data-testid={`charge-${charge.id}`}>
                  <th scope="row">{formatDateTime(charge.createdAt)}</th>
                  <td>
                    {CHARGE_TYPES[charge.type] ?? charge.type}
                    {typeof charge.overtimeMinutes === 'number' &&
                      ` (${charge.overtimeMinutes} min)`}
                  </td>
                  <td>{formatEuros(charge.amount)}</td>
                  <td data-testid={`charge-status-${charge.id}`} data-status={charge.status}>
                    {CHARGE_STATUSES[charge.status] ?? charge.status}
                  </td>
                  <td>{tripName(charge.tripId)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  );
}

function isUpcoming(booking: Booking): boolean {
  return booking.status === 'CONFIRMED';
}

function BookingList(props: {
  id: string;
  title: string;
  empty: string;
  bookings: Load<Booking[]>;
  shown: Booking[];
  busy: boolean;
  onCancel: (booking: Booking) => void;
}) {
  const { id, title, empty, bookings, shown, busy, onCancel } = props;
  return (
    <section className="card" aria-labelledby={`${id}-heading`} id={id}>
      <h2 id={`${id}-heading`}>{title}</h2>
      {bookings.status === 'loading' && <p role="status">Loading bookings…</p>}
      {bookings.status === 'error' && (
        <p role="alert" className="error">
          Could not load your bookings.
        </p>
      )}
      {bookings.status === 'ok' && shown.length === 0 && <p className="empty">{empty}</p>}
      {shown.length > 0 && (
        <ul className="item-list">
          {shown.map((booking) => (
            <li key={booking.id} data-testid={`booking-${booking.id}`}>
              {typeName(booking.bikeType)} at {booking.hub}, {formatDateTime(booking.startAt)} –{' '}
              {formatDateTime(booking.endAt)} ·{' '}
              <span data-testid={`booking-status-${booking.id}`} data-status={booking.status}>
                {STATUS_LABELS[booking.status] ?? booking.status}
              </span>
              {booking.assignedBike && <> · e-bike {booking.assignedBike}</>}
              {booking.status === 'CONFIRMED' && (
                <>
                  {' '}
                  <button
                    type="button"
                    id={`cancel-booking-${booking.id}`}
                    aria-label={`Cancel the booking at ${booking.hub} on ${formatDateTime(booking.startAt)}`}
                    disabled={busy}
                    onClick={() => onCancel(booking)}
                  >
                    Cancel
                  </button>
                </>
              )}
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

/** A full hub: the backend suggests the nearest hub with free docks. */
function endTripMessage(e: unknown): string | null {
  if (e instanceof ApiError && e.status === 409 && e.problem?.suggestedHub) {
    return `${e.problem.detail ?? 'This hub is full'}. Nearest hub with free docks: ${e.problem.suggestedHub}.`;
  }
  return null;
}
