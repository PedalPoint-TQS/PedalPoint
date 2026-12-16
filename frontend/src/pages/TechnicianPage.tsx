import { useEffect, useRef, useState } from 'react';
import { closeTicket, getMyTickets, type Ticket } from '../api';
import { useAuth } from '../auth';
import { formatDateTime } from '../format';
import { isTechnician } from '../roles';
import { NO_ACCESS, severityName, ticketError, ticketTypeName } from '../tickets';
import { useApi, useApiAction } from '../useApi';

const CLOSE_FAILED = 'Could not close the ticket. Please try again.';

/** Technician page (PDP-468): my open tickets, critical first, then the nearest deadline. */
export function TechnicianPage() {
  const { roles } = useAuth();
  if (!isTechnician(roles)) {
    return <NoAccess />;
  }
  return <MyTickets />;
}

function NoAccess() {
  return (
    <section aria-labelledby="technician-heading" className="fleet-page">
      <h1 id="technician-heading">My tickets</h1>
      <p id="no-access" role="alert" className="error">
        {NO_ACCESS}
      </p>
    </section>
  );
}

function MyTickets() {
  const run = useApiAction();
  // bumped after closing a ticket, so the list is loaded again
  const [version, setVersion] = useState(0);
  const tickets = useApi(getMyTickets, [version]);
  const [message, setMessage] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const messageRef = useRef<HTMLParagraphElement>(null);
  const errorRef = useRef<HTMLParagraphElement>(null);

  // after closing a ticket the focus goes to the result: its row and button are gone
  useEffect(() => {
    if (error) errorRef.current?.focus();
    else if (message) messageRef.current?.focus();
  }, [message, error]);

  // the token was valid but the role changed since the login
  if (tickets.status === 'error' && tickets.httpStatus === 403) {
    return <NoAccess />;
  }

  async function close(ticket: Ticket) {
    setError(null);
    setMessage(null);
    setBusy(true);
    try {
      const closed = await run((token) => closeTicket(ticket.id, token));
      setMessage(
        closed.slaBreached
          ? `Ticket ${ticket.id} (${ticket.bikeCode}) closed after its deadline.`
          : `Ticket ${ticket.id} (${ticket.bikeCode}) closed.`,
      );
      setVersion((v) => v + 1);
    } catch (e) {
      setError(ticketError(e, CLOSE_FAILED));
    } finally {
      setBusy(false);
    }
  }

  return (
    <section aria-labelledby="technician-heading" className="fleet-page">
      <h1 id="technician-heading">My tickets</h1>
      {message && (
        <p id="tickets-message" role="status" className="success" tabIndex={-1} ref={messageRef}>
          {message}
        </p>
      )}
      {error && (
        <p id="tickets-error" role="alert" className="error" tabIndex={-1} ref={errorRef}>
          {error}
        </p>
      )}

      {tickets.status === 'loading' && <p role="status">Loading tickets…</p>}
      {tickets.status === 'error' && (
        <p role="alert" className="error">
          Could not load the tickets.
        </p>
      )}
      {tickets.status === 'ok' && tickets.data.length === 0 && (
        <p id="no-my-tickets" className="empty">
          You have no open tickets.
        </p>
      )}
      {tickets.status === 'ok' && tickets.data.length > 0 && (
        <div className="table-scroll" tabIndex={0}>
          <table id="my-tickets-table" aria-labelledby="technician-heading">
            <caption className="muted">Critical first, then the nearest deadline</caption>
            <thead>
              <tr>
                <th scope="col">Ticket</th>
                <th scope="col">E-bike</th>
                <th scope="col">Hub</th>
                <th scope="col">Type</th>
                <th scope="col">Severity</th>
                <th scope="col">Deadline</th>
                <th scope="col">Out of SLA</th>
                <th scope="col">Description</th>
                <th scope="col">Action</th>
              </tr>
            </thead>
            <tbody>
              {tickets.data.map((ticket) => (
                <tr key={ticket.id} data-testid={`my-ticket-${ticket.id}`}>
                  <th scope="row">#{ticket.id}</th>
                  <td>{ticket.bikeCode}</td>
                  <td>{ticket.hub ?? 'Not at a hub'}</td>
                  <td>{ticketTypeName(ticket.type)}</td>
                  <td data-severity={ticket.severity}>
                    <span className="badge">{severityName(ticket.severity)}</span>
                  </td>
                  <td>{formatDateTime(ticket.slaDeadline)}</td>
                  <td className={ticket.outOfSla ? 'error' : undefined}>
                    {ticket.outOfSla ? 'Yes' : 'No'}
                  </td>
                  <td>{ticket.description ?? ''}</td>
                  <td>
                    <button
                      type="button"
                      id={`close-ticket-${ticket.id}`}
                      aria-label={`Close ticket ${ticket.id} (${ticket.bikeCode})`}
                      disabled={busy}
                      onClick={() => close(ticket)}
                    >
                      Close
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  );
}
