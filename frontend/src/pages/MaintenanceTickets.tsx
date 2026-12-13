import { useEffect, useRef, useState, type FormEvent } from 'react';
import { openTicket, type Ticket, type TicketSeverity, type TicketType } from '../api';
import { formatDateTime } from '../format';
import { SEVERITIES, TICKET_TYPES, severityName, ticketError, ticketTypeName } from '../tickets';
import { useApiAction, type Load } from '../useApi';

// PDP-468: the maintenance tickets on the operator page: the open tickets, assigning them and opening one

const EMAIL_REQUIRED = "Enter the technician's email";
const EMAIL_INVALID = 'Enter a valid email address';
const CODE_REQUIRED = 'Enter the e-bike code';
const CODE_TOO_LONG = 'The code can have at most 20 characters';
const DESCRIPTION_TOO_LONG = 'The description can have at most 500 characters';
const OPEN_FAILED = 'Could not open the ticket. Please try again.';
/** Same limits as the backend (OpenTicketRequest). */
const MAX_CODE_LENGTH = 20;
const MAX_DESCRIPTION_LENGTH = 500;

/** The open tickets, most urgent first (the backend's order), each with a field to assign it. */
export function OpenTickets({
  tickets,
  busy,
  onAssign,
  onInvalid,
}: {
  tickets: Load<Ticket[]>;
  busy: boolean;
  onAssign: (ticket: Ticket, technicianEmail: string) => void;
  /** An email that is not sent: the message to show. */
  onInvalid: (message: string) => void;
}) {
  return (
    <>
      <h3 id="open-tickets-heading">Open tickets</h3>
      {tickets.status === 'loading' && <p role="status">Loading tickets…</p>}
      {tickets.status === 'error' && (
        <p role="alert" className="error">
          Could not load the tickets.
        </p>
      )}
      {tickets.status === 'ok' && tickets.data.length === 0 && (
        <p id="no-open-tickets" className="empty">
          No open tickets.
        </p>
      )}
      {tickets.status === 'ok' && tickets.data.length > 0 && (
        <div className="table-scroll" tabIndex={0}>
          <table id="tickets-table" aria-labelledby="open-tickets-heading">
            <caption className="muted">Critical first, then the nearest deadline</caption>
            <thead>
              <tr>
                <th scope="col">Ticket</th>
                <th scope="col">E-bike</th>
                <th scope="col">Type</th>
                <th scope="col">Severity</th>
                <th scope="col">Deadline</th>
                <th scope="col">Technician</th>
                <th scope="col">Out of SLA</th>
                <th scope="col">Assign</th>
              </tr>
            </thead>
            <tbody>
              {tickets.data.map((ticket) => (
                <tr key={ticket.id} data-testid={`ticket-${ticket.id}`}>
                  <th scope="row">#{ticket.id}</th>
                  <td>{ticket.bikeCode}</td>
                  <td>{ticketTypeName(ticket.type)}</td>
                  <td data-severity={ticket.severity}>
                    <span className="badge">{severityName(ticket.severity)}</span>
                  </td>
                  <td>{formatDateTime(ticket.slaDeadline)}</td>
                  <td data-testid={`ticket-technician-${ticket.id}`}>
                    {ticket.technicianEmail ?? 'Not assigned'}
                  </td>
                  <td
                    data-testid={`ticket-sla-${ticket.id}`}
                    className={ticket.outOfSla ? 'error' : undefined}
                  >
                    {ticket.outOfSla ? 'Yes' : 'No'}
                  </td>
                  <td>
                    <AssignForm
                      ticket={ticket}
                      busy={busy}
                      onAssign={onAssign}
                      onInvalid={onInvalid}
                    />
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </>
  );
}

function AssignForm({
  ticket,
  busy,
  onAssign,
  onInvalid,
}: {
  ticket: Ticket;
  busy: boolean;
  onAssign: (ticket: Ticket, technicianEmail: string) => void;
  onInvalid: (message: string) => void;
}) {
  const [email, setEmail] = useState('');

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const trimmed = email.trim();
    if (!trimmed) onInvalid(EMAIL_REQUIRED);
    else if (!/^[^\s@]+@[^\s@]+$/.test(trimmed)) onInvalid(EMAIL_INVALID);
    else onAssign(ticket, trimmed);
  }

  return (
    <form
      id={`assign-form-${ticket.id}`}
      aria-label={`Assign ticket ${ticket.id}`}
      onSubmit={handleSubmit}
      noValidate
    >
      <input
        id={`assign-email-${ticket.id}`}
        type="email"
        aria-label={`Technician email for ticket ${ticket.id} (${ticket.bikeCode})`}
        placeholder="technician@ua.pt"
        value={email}
        onChange={(e) => setEmail(e.target.value)}
      />{' '}
      <button
        type="submit"
        id={`assign-submit-${ticket.id}`}
        aria-label={`Assign ticket ${ticket.id} (${ticket.bikeCode})`}
        disabled={busy}
      >
        Assign
      </button>
    </form>
  );
}

/** Opens a ticket for an e-bike by its code; the e-bike goes to MAINTENANCE. */
export function OpenTicketForm({ onOpened }: { onOpened: (ticket: Ticket) => void }) {
  const run = useApiAction();
  const [code, setCode] = useState('');
  const [type, setType] = useState<TicketType>('REPAIR');
  const [severity, setSeverity] = useState<TicketSeverity>('NORMAL');
  const [description, setDescription] = useState('');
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
    if (description.trim().length > MAX_DESCRIPTION_LENGTH) return DESCRIPTION_TOO_LONG;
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
      const text = description.trim();
      const ticket = await run((token) =>
        openTicket(
          { bikeCode: code.trim(), type, severity, ...(text ? { description: text } : {}) },
          token,
        ),
      );
      setCode('');
      setDescription('');
      onOpened(ticket);
    } catch (e) {
      fail(ticketError(e, OPEN_FAILED));
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <>
      <h3 id="open-ticket-heading">Open a ticket</h3>
      <form
        id="open-ticket-form"
        aria-labelledby="open-ticket-legend"
        onSubmit={handleSubmit}
        noValidate
      >
        <fieldset className="fields-2">
          <legend id="open-ticket-legend" className="visually-hidden">
            New ticket
          </legend>
          <div className="field">
            <label htmlFor="ticket-code">E-bike code</label>
            <input
              id="ticket-code"
              required
              value={code}
              onChange={(e) => setCode(e.target.value)}
            />
          </div>
          <div className="field">
            <label htmlFor="ticket-type">Ticket type</label>
            <select
              id="ticket-type"
              value={type}
              onChange={(e) => setType(e.target.value as TicketType)}
            >
              {TICKET_TYPES.map((t) => (
                <option key={t} value={t}>
                  {ticketTypeName(t)}
                </option>
              ))}
            </select>
          </div>
          <div className="field">
            <label htmlFor="ticket-severity">Severity</label>
            <select
              id="ticket-severity"
              value={severity}
              onChange={(e) => setSeverity(e.target.value as TicketSeverity)}
            >
              {SEVERITIES.map((s) => (
                <option key={s} value={s}>
                  {severityName(s)}
                </option>
              ))}
            </select>
          </div>
          <div className="field field-wide">
            <label htmlFor="ticket-description">Description (optional)</label>
            <textarea
              id="ticket-description"
              rows={3}
              value={description}
              onChange={(e) => setDescription(e.target.value)}
            />
          </div>
          {error && (
            <p id="open-ticket-error" role="alert" className="error" tabIndex={-1} ref={errorRef}>
              {error}
            </p>
          )}
          <button type="submit" id="open-ticket-submit" disabled={submitting}>
            {submitting ? 'Opening…' : 'Open ticket'}
          </button>
        </fieldset>
      </form>
    </>
  );
}
