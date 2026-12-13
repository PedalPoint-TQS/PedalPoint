import { useEffect, useRef, useState, type FormEvent } from 'react';
import {
  ApiError,
  errorMessage,
  assignTicket,
  getFleet,
  getHubs,
  getTickets,
  reactivateBike,
  registerBike,
  retireBike,
  type BikeState,
  type BikeType,
  type FleetBike,
  type FleetFilter,
  type Hub,
  type Ticket,
} from '../api';
import { useAuth } from '../auth';
import { TYPE_ORDER, typeName } from '../bikes';
import { canManageFleet } from '../roles';
import { NO_ACCESS, ticketError } from '../tickets';
import { useApi, useApiAction } from '../useApi';
import { OpenTicketForm, OpenTickets } from './MaintenanceTickets';

const CODE_REQUIRED = 'Enter the e-bike code';
const CODE_TOO_LONG = 'The code can have at most 20 characters';
const BATTERY_RANGE = 'The battery must be a whole number from 0 to 100';
const HUB_REQUIRED = 'Choose a hub';
const HUBS_FAILED = 'Could not load the hubs.';
const REGISTER_FAILED = 'Could not register the e-bike. Please try again.';
const RETIRE_FAILED = 'Could not retire the e-bike. Please try again.';
const REACTIVATE_FAILED = 'Could not reactivate the e-bike. Please try again.';
const ASSIGN_FAILED = 'Could not assign the ticket. Please try again.';
/** Same limit as the backend (RegisterBikeRequest). */
const MAX_CODE_LENGTH = 20;

const STATES: BikeState[] = [
  'AVAILABLE',
  'RESERVED',
  'IN_USE',
  'CHARGING',
  'MAINTENANCE',
  'RETIRED',
];
const STATE_LABELS: Record<string, string> = {
  AVAILABLE: 'Available',
  RESERVED: 'Reserved',
  IN_USE: 'In use',
  CHARGING: 'Charging',
  MAINTENANCE: 'Maintenance',
  RETIRED: 'Retired',
};

/** Why an e-bike cannot be retired now (the backend would answer 409), or null when it can. */
const CANNOT_RETIRE: Partial<Record<BikeState, string>> = {
  RESERVED: 'Reserved',
  IN_USE: 'In use',
};

/** The message for a failed fleet action: 403 has its own, 400/409 the backend's detail. */
function actionError(e: unknown, generic: string): string {
  if (e instanceof ApiError && e.status === 403) return NO_ACCESS;
  return errorMessage(e, generic);
}

/** Operator page (PDP-51, PDP-468): the fleet with its filters, the register form and the open tickets. */
export function OperatorPage() {
  const { roles } = useAuth();
  if (!canManageFleet(roles)) {
    return <NoAccess />;
  }
  return <FleetManagement />;
}

function NoAccess() {
  return (
    <section aria-labelledby="operator-heading" className="fleet-page">
      <h1 id="operator-heading">Fleet</h1>
      <p id="no-access" role="alert" className="error">
        {NO_ACCESS}
      </p>
    </section>
  );
}

function FleetManagement() {
  const run = useApiAction();
  const [filter, setFilter] = useState<FleetFilter>({});
  // bumped after an action, so the lists are loaded again (a ticket changes the e-bike's state)
  const [version, setVersion] = useState(0);
  const hubs = useApi(getHubs, []);
  const fleet = useApi((token) => getFleet(filter, token), [filter.hubId, filter.state, version]);
  const tickets = useApi((token) => getTickets('OPEN', token), [version]);
  const [message, setMessage] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const messageRef = useRef<HTMLParagraphElement>(null);
  const errorRef = useRef<HTMLParagraphElement>(null);

  // after an action the focus goes to its result: the button that was used may change or be gone
  useEffect(() => {
    if (error) errorRef.current?.focus();
    else if (message) messageRef.current?.focus();
  }, [message, error]);

  // the token was valid but the role changed since the login: same message as for a user
  if (fleet.status === 'error' && fleet.httpStatus === 403) {
    return <NoAccess />;
  }

  async function act(
    call: () => Promise<string>,
    generic: string,
    describe: (e: unknown, generic: string) => string = actionError,
  ) {
    setError(null);
    setMessage(null);
    setBusy(true);
    try {
      setMessage(await call());
      setVersion((v) => v + 1);
    } catch (e) {
      setError(describe(e, generic));
    } finally {
      setBusy(false);
    }
  }

  const retire = (bike: FleetBike) =>
    act(async () => {
      await run((token) => retireBike(bike.id, token));
      return `${bike.code} retired.`;
    }, RETIRE_FAILED);

  const reactivate = (bike: FleetBike) =>
    act(async () => {
      const back = await run((token) => reactivateBike(bike.id, token));
      return `${bike.code} reactivated: ${STATE_LABELS[back.state] ?? back.state}.`;
    }, REACTIVATE_FAILED);

  function registered(bike: FleetBike) {
    setError(null);
    setMessage(`${bike.code} registered at ${bike.hub}.`);
    // the filters are cleared, so the new e-bike is in the list
    setFilter({});
    setVersion((v) => v + 1);
  }

  const assign = (ticket: Ticket, technicianEmail: string) =>
    act(
      async () => {
        await run((token) => assignTicket(ticket.id, technicianEmail, token));
        return `Ticket ${ticket.id} (${ticket.bikeCode}) assigned to ${technicianEmail}.`;
      },
      ASSIGN_FAILED,
      ticketError,
    );

  function invalidAssignment(text: string) {
    setMessage(null);
    setError(text);
  }

  function opened(ticket: Ticket) {
    setError(null);
    setMessage(`Ticket ${ticket.id} opened for ${ticket.bikeCode}.`);
    setVersion((v) => v + 1);
  }

  const hubList = hubs.status === 'ok' ? hubs.data : [];

  return (
    <section aria-labelledby="operator-heading" className="fleet-page">
      <h1 id="operator-heading">Fleet</h1>
      {message && (
        <p id="fleet-message" role="status" className="success" tabIndex={-1} ref={messageRef}>
          {message}
        </p>
      )}
      {error && (
        <p id="fleet-error" role="alert" className="error" tabIndex={-1} ref={errorRef}>
          {error}
        </p>
      )}

      <section className="card" aria-labelledby="fleet-list-heading" id="fleet">
        <h2 id="fleet-list-heading">E-bikes</h2>
        <form
          id="fleet-filter"
          aria-label="Filter the e-bikes"
          onSubmit={(e) => e.preventDefault()}
        >
          <fieldset className="fields-row">
            <legend className="visually-hidden">Filter</legend>
            <div className="field">
              <label htmlFor="filter-hub">Filter by hub</label>
              <select
                id="filter-hub"
                value={filter.hubId ?? ''}
                onChange={(e) =>
                  setFilter((f) => ({
                    ...f,
                    hubId: e.target.value ? Number(e.target.value) : undefined,
                  }))
                }
              >
                <option value="">All hubs</option>
                {hubList.map((hub) => (
                  <option key={hub.id} value={hub.id}>
                    {hub.name}
                  </option>
                ))}
              </select>
            </div>
            <div className="field">
              <label htmlFor="filter-state">Filter by state</label>
              <select
                id="filter-state"
                value={filter.state ?? ''}
                onChange={(e) =>
                  setFilter((f) => ({
                    ...f,
                    state: e.target.value ? (e.target.value as BikeState) : undefined,
                  }))
                }
              >
                <option value="">All states</option>
                {STATES.map((state) => (
                  <option key={state} value={state}>
                    {STATE_LABELS[state]}
                  </option>
                ))}
              </select>
            </div>
          </fieldset>
        </form>

        {fleet.status === 'loading' && <p role="status">Loading e-bikes…</p>}
        {fleet.status === 'error' && (
          <p role="alert" className="error">
            Could not load the e-bikes.
          </p>
        )}
        {fleet.status === 'ok' && fleet.data.length === 0 && (
          <p id="no-fleet-bikes" className="empty">
            No e-bikes match.
          </p>
        )}
        {fleet.status === 'ok' && fleet.data.length > 0 && (
          <div className="table-scroll" tabIndex={0}>
            <table id="fleet-table" aria-labelledby="fleet-list-heading">
              <caption className="muted">Ordered by hub, then code</caption>
              <thead>
                <tr>
                  <th scope="col">Code</th>
                  <th scope="col">Type</th>
                  <th scope="col">State</th>
                  <th scope="col">Battery</th>
                  <th scope="col">Hub</th>
                  <th scope="col">Action</th>
                </tr>
              </thead>
              <tbody>
                {fleet.data.map((bike) => (
                  <tr key={bike.id} data-testid={`fleet-bike-${bike.code}`}>
                    <th scope="row">{bike.code}</th>
                    <td>{typeName(bike.type)}</td>
                    <td data-testid={`fleet-state-${bike.code}`} data-state={bike.state}>
                      <span className="badge">{STATE_LABELS[bike.state] ?? bike.state}</span>
                    </td>
                    <td>{bike.batteryLevel}%</td>
                    <td>{bike.hub ?? 'On a trip'}</td>
                    <td>
                      {bike.state === 'RETIRED' ? (
                        <button
                          type="button"
                          id={`reactivate-${bike.code}`}
                          aria-label={`Reactivate ${bike.code}`}
                          disabled={busy}
                          onClick={() => reactivate(bike)}
                        >
                          Reactivate
                        </button>
                      ) : (
                        <RetireButton bike={bike} busy={busy} onRetire={retire} />
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      <RegisterForm hubs={hubList} hubsFailed={hubs.status === 'error'} onRegistered={registered} />

      <section className="card" aria-labelledby="tickets-heading" id="maintenance-tickets">
        <h2 id="tickets-heading">Maintenance tickets</h2>
        <OpenTickets
          tickets={tickets}
          busy={busy}
          onAssign={assign}
          onInvalid={invalidAssignment}
        />
        <OpenTicketForm onOpened={opened} />
      </section>
    </section>
  );
}

/** "Retire", disabled with the reason next to it when the backend would refuse it (reserved, in use). */
function RetireButton({
  bike,
  busy,
  onRetire,
}: {
  bike: FleetBike;
  busy: boolean;
  onRetire: (bike: FleetBike) => void;
}) {
  const reason = CANNOT_RETIRE[bike.state];
  const reasonId = `retire-reason-${bike.code}`;
  return (
    <>
      <button
        type="button"
        id={`retire-${bike.code}`}
        aria-label={`Retire ${bike.code}`}
        aria-describedby={reason ? reasonId : undefined}
        disabled={busy || reason !== undefined}
        onClick={() => onRetire(bike)}
      >
        Retire
      </button>
      {reason && (
        <span id={reasonId} className="muted">
          {' '}
          {reason}
        </span>
      )}
    </>
  );
}

function RegisterForm({
  hubs,
  hubsFailed,
  onRegistered,
}: {
  hubs: Hub[];
  /** GET /api/hubs failed: no hub can be chosen, so the form cannot be sent. */
  hubsFailed: boolean;
  onRegistered: (bike: FleetBike) => void;
}) {
  const run = useApiAction();
  const [code, setCode] = useState('');
  const [type, setType] = useState<BikeType>('E_BIKE');
  const [battery, setBattery] = useState('100');
  const [hubId, setHubId] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);
  // counts the failed submits, so the focus moves to the error again when its text is the same
  const [failures, setFailures] = useState(0);
  const errorRef = useRef<HTMLParagraphElement>(null);

  useEffect(() => {
    if (error) errorRef.current?.focus();
  }, [error, failures]);

  function fail(text: string) {
    setError(text);
    setFailures((n) => n + 1);
  }

  function check(): string | null {
    const trimmed = code.trim();
    if (!trimmed) return CODE_REQUIRED;
    if (trimmed.length > MAX_CODE_LENGTH) return CODE_TOO_LONG;
    const level = Number(battery);
    if (battery.trim() === '' || !Number.isInteger(level) || level < 0 || level > 100) {
      return BATTERY_RANGE;
    }
    if (!hubId) return HUB_REQUIRED;
    return null;
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const problem = check();
    if (problem) {
      fail(problem);
      return;
    }
    setError(null);
    setSubmitting(true);
    try {
      const bike = await run((token) =>
        registerBike(
          { code: code.trim(), type, hubId: Number(hubId), batteryLevel: Number(battery) },
          token,
        ),
      );
      setCode('');
      setBattery('100');
      onRegistered(bike);
    } catch (e) {
      fail(actionError(e, REGISTER_FAILED));
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <section className="card" aria-labelledby="register-heading">
      <h2 id="register-heading">Register an e-bike</h2>
      <form
        id="register-bike-form"
        aria-labelledby="register-legend"
        onSubmit={handleSubmit}
        noValidate
      >
        <fieldset className="fields-2">
          <legend id="register-legend" className="visually-hidden">
            New e-bike
          </legend>
          <div className="field">
            <label htmlFor="register-code">Code</label>
            <input
              id="register-code"
              required
              value={code}
              onChange={(e) => setCode(e.target.value)}
            />
          </div>
          <div className="field">
            <label htmlFor="register-type">Type</label>
            <select
              id="register-type"
              value={type}
              onChange={(e) => setType(e.target.value as BikeType)}
            >
              {TYPE_ORDER.map((t) => (
                <option key={t} value={t}>
                  {typeName(t)}
                </option>
              ))}
            </select>
          </div>
          <div className="field">
            <label htmlFor="register-battery">Battery (%)</label>
            <input
              id="register-battery"
              type="number"
              min={0}
              max={100}
              step={1}
              required
              value={battery}
              onChange={(e) => setBattery(e.target.value)}
            />
          </div>
          <div className="field">
            <label htmlFor="register-hub">Hub</label>
            <select
              id="register-hub"
              required
              value={hubId}
              onChange={(e) => setHubId(e.target.value)}
            >
              <option value="">Choose a hub</option>
              {hubs.map((hub) => (
                <option key={hub.id} value={hub.id}>
                  {hub.name}
                </option>
              ))}
            </select>
          </div>
          {hubsFailed && (
            <p id="hubs-error" role="alert" className="error">
              {HUBS_FAILED}
            </p>
          )}
          {error && (
            <p id="register-error" role="alert" className="error" tabIndex={-1} ref={errorRef}>
              {error}
            </p>
          )}
          <button type="submit" id="register-submit" disabled={submitting || hubsFailed}>
            {submitting ? 'Registering…' : 'Register e-bike'}
          </button>
        </fieldset>
      </form>
    </section>
  );
}
