import { useEffect, useRef, useState, type FormEvent } from 'react';
import { Link, useNavigate, useParams } from 'react-router';
import {
  createBooking,
  errorMessage,
  getAvailableBikes,
  getHubs,
  startTrip,
  type BikeType,
} from '../api';
import { groupByType, TYPE_ORDER, typeLabel, typeName } from '../bikes';
import { localInputToIso } from '../format';
import type { ActivityState } from './ActivityPage';
import { useApi, useApiAction } from '../useApi';

const MISSING_PERIOD = 'Choose a start and an end';
const END_BEFORE_START = 'The end must be after the start';
const BOOKING_FAILED = 'Could not book the e-bike. Please try again.';
const UNLOCK_FAILED = 'Could not unlock the e-bike. Please try again.';

export function HubBikesPage() {
  const { hubId = '' } = useParams();
  const navigate = useNavigate();
  const run = useApiAction();
  // the bikes endpoint does not return the hub, so the name comes from the hub list
  const hubs = useApi(getHubs, []);
  const bikes = useApi((token) => getAvailableBikes(hubId, token), [hubId]);
  const [unlockError, setUnlockError] = useState<string | null>(null);
  const [unlocking, setUnlocking] = useState<string | null>(null);
  const unlockErrorRef = useFocusOn(unlockError);
  const hubNumber = Number(hubId);

  const hubName =
    hubs.status === 'ok' ? hubs.data.find((h) => String(h.id) === hubId)?.name : undefined;

  async function unlock(code: string) {
    setUnlockError(null);
    setUnlocking(code);
    try {
      await run((token) => startTrip(code, token));
      const state: ActivityState = { message: `Trip started on ${code}.` };
      navigate('/activity', { state });
    } catch (e) {
      setUnlockError(errorMessage(e, UNLOCK_FAILED));
      setUnlocking(null);
    }
  }

  return (
    <section aria-labelledby="hub-heading">
      <p>
        <Link to="/hubs" id="back-to-hubs">
          ← All hubs
        </Link>
      </p>
      <h1 id="hub-heading">{hubName ?? `Hub ${hubId}`}</h1>

      <h2>Available now</h2>
      {unlockError && (
        <p id="unlock-error" role="alert" className="error" tabIndex={-1} ref={unlockErrorRef}>
          {unlockError}
        </p>
      )}
      {bikes.status === 'loading' && <p role="status">Loading e-bikes…</p>}
      {bikes.status === 'error' && (
        <p role="alert" className="error">
          {bikes.httpStatus === 404 ? 'This hub does not exist.' : 'Could not load the e-bikes.'}
        </p>
      )}
      {bikes.status === 'ok' && bikes.data.length === 0 && (
        <p id="no-bikes" className="empty">
          No e-bikes are available at this hub right now.
        </p>
      )}
      {bikes.status === 'ok' &&
        groupByType(bikes.data).map(([type, group]) => (
          <section key={type} aria-labelledby={`type-${type}`} data-testid={`bike-group-${type}`}>
            <h3 id={`type-${type}`}>
              {typeLabel(type)} ({group.length})
            </h3>
            <ul className="bike-list">
              {group.map((bike) => (
                <li key={bike.id} data-testid={`bike-${bike.code}`} className="card">
                  <strong>{bike.code}</strong>
                  <span className="visually-hidden"> · </span>
                  <span className="battery">
                    <span className="battery-meter" aria-hidden="true">
                      <span
                        className="battery-level"
                        style={{ width: `${Math.min(100, Math.max(0, bike.batteryLevel))}%` }}
                      />
                    </span>
                    battery {bike.batteryLevel}%
                  </span>{' '}
                  <button
                    type="button"
                    id={`unlock-${bike.code}`}
                    aria-label={`Unlock ${bike.code}`}
                    disabled={unlocking !== null}
                    onClick={() => unlock(bike.code)}
                  >
                    {unlocking === bike.code ? 'Unlocking…' : 'Unlock'}
                  </button>
                </li>
              ))}
            </ul>
          </section>
        ))}

      {/* only for a hub that exists: its e-bikes were listed (the list can be empty) */}
      {bikes.status === 'ok' && Number.isInteger(hubNumber) && (
        <>
          <h2>Book for later</h2>
          <div className="booking-forms">
            {TYPE_ORDER.map((type) => (
              <BookingForm key={type} hubId={hubNumber} type={type} />
            ))}
          </div>
        </>
      )}
    </section>
  );
}

function BookingForm({ hubId, type }: { hubId: number; type: BikeType }) {
  const navigate = useNavigate();
  const run = useApiAction();
  const [start, setStart] = useState('');
  const [end, setEnd] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const errorRef = useFocusOn(error);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const startAt = localInputToIso(start);
    const endAt = localInputToIso(end);
    if (!startAt || !endAt) {
      setError(MISSING_PERIOD);
      return;
    }
    if (endAt <= startAt) {
      setError(END_BEFORE_START);
      return;
    }
    setError(null);
    setSubmitting(true);
    try {
      await run((token) => createBooking({ hubId, bikeType: type, startAt, endAt }, token));
      const state: ActivityState = { message: `${typeName(type)} booked.` };
      navigate('/activity', { state });
    } catch (e) {
      setError(errorMessage(e, BOOKING_FAILED));
      setSubmitting(false);
    }
  }

  const name = typeName(type);
  return (
    <form
      id={`book-form-${type}`}
      aria-labelledby={`book-heading-${type}`}
      onSubmit={handleSubmit}
      noValidate
      className="card"
    >
      {/* the legend names the group, so "Start" and "End" are read with the e-bike type */}
      <fieldset>
        <legend id={`book-heading-${type}`}>
          Book {/^[aeiou]/i.test(name) ? 'an' : 'a'} {name.toLowerCase()}
        </legend>
        <div className="field">
          <label htmlFor={`book-start-${type}`}>Start</label>
          <input
            id={`book-start-${type}`}
            type="datetime-local"
            required
            value={start}
            onChange={(e) => setStart(e.target.value)}
          />
        </div>
        <div className="field">
          <label htmlFor={`book-end-${type}`}>End</label>
          <input
            id={`book-end-${type}`}
            type="datetime-local"
            required
            value={end}
            onChange={(e) => setEnd(e.target.value)}
          />
        </div>
        {error && (
          <p id={`book-error-${type}`} role="alert" className="error" tabIndex={-1} ref={errorRef}>
            {error}
          </p>
        )}
        <button type="submit" id={`book-submit-${type}`} disabled={submitting}>
          {submitting ? 'Booking…' : `Book ${name.toLowerCase()}`}
        </button>
      </fieldset>
    </form>
  );
}

/** Moves the focus to the element (an error message) each time `text` is set. */
function useFocusOn(text: string | null) {
  const ref = useRef<HTMLParagraphElement>(null);
  useEffect(() => {
    if (text) ref.current?.focus();
  }, [text]);
  return ref;
}
