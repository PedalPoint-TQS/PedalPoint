import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import type { Ticket } from '../api';
import { formatDateTime } from '../format';
import { axeViolations } from '../test/axe';
import { fakeJwt } from '../test/jwt';
import { authHeader, mockApi, renderApp } from '../test/utils';

// PDP-468: the technician's page: my open tickets, and closing them

const TECHNICIAN = fakeJwt(['TECHNICIAN']);
const NO_ACCESS = 'You do not have access to this page';

function ticket(overrides: Partial<Ticket>): Ticket {
  return {
    id: 1,
    bikeId: 2,
    bikeCode: 'EB-002',
    hub: 'Reitoria',
    type: 'REPAIR',
    severity: 'NORMAL',
    description: null,
    status: 'OPEN',
    openedAt: '2026-12-10T09:00:00Z',
    slaDeadline: '2026-12-13T09:00:00Z',
    technicianEmail: 'demo-technician@ua.pt',
    closedAt: null,
    outOfSla: false,
    slaBreached: false,
    ...overrides,
  };
}

// in the backend's order: critical first, then the nearest deadline
const MINE: Ticket[] = [
  ticket({
    id: 7,
    bikeCode: 'EB-003',
    type: 'BATTERY_SWAP',
    severity: 'CRITICAL',
    slaDeadline: '2026-12-09T09:00:00Z',
    description: 'Battery does not charge',
    outOfSla: true,
  }),
  ticket({ id: 5, hub: null }),
];

type Reply = { status: number; body?: unknown };

/** My open tickets in the order the test gave; closing one removes it. `override` answers first. */
function fakeTechnicianApi(
  options: {
    tickets?: Ticket[];
    override?: (method: string, url: string) => Reply | undefined;
  } = {},
) {
  const tickets = (options.tickets ?? MINE).map((t) => ({ ...t }));
  return mockApi((url, init) => {
    const method = init.method ?? 'GET';
    const overridden = options.override?.(method, url);
    if (overridden) return overridden;
    if (method === 'GET' && url === '/api/technician/tickets') {
      return { status: 200, body: tickets.filter((t) => t.status === 'OPEN') };
    }
    const close = url.match(/^\/api\/technician\/tickets\/(\d+)\/close$/);
    if (method === 'POST' && close) {
      const t = tickets.find((x) => x.id === Number(close[1]))!;
      t.status = 'CLOSED';
      t.closedAt = '2026-12-12T10:00:00Z';
      t.slaBreached = t.outOfSla;
      return { status: 200, body: t };
    }
    return { status: 404 };
  });
}

async function openMyTickets(token = TECHNICIAN) {
  renderApp('/technician', token);
  return screen.findByRole('table', { name: 'My tickets' });
}

describe('My tickets', () => {
  it('lists my open tickets in the order of the API (critical first, then the nearest deadline), with my token', async () => {
    const fetchMock = fakeTechnicianApi();
    const table = await openMyTickets();

    const rows = within(table).getAllByRole('row').slice(1);
    expect(rows.map((r) => within(r).getByRole('rowheader').textContent)).toEqual(['#7', '#5']);
    const cells = (row: HTMLElement) =>
      within(row)
        .getAllByRole('cell')
        .slice(0, 7)
        .map((c) => c.textContent);
    expect(cells(rows[0])).toEqual([
      'EB-003',
      'Reitoria',
      'Battery swap',
      'Critical',
      formatDateTime('2026-12-09T09:00:00Z'),
      'Yes',
      'Battery does not charge',
    ]);
    expect(cells(rows[1])).toEqual([
      'EB-002',
      'Not at a hub',
      'Repair',
      'Normal',
      formatDateTime('2026-12-13T09:00:00Z'),
      'No',
      '',
    ]);
    const [[, init]] = fetchMock.mock.calls;
    expect(authHeader(init)).toBe(`Bearer ${TECHNICIAN}`);
  });

  it('says so when I have no open ticket', async () => {
    fakeTechnicianApi({ tickets: [] });
    renderApp('/technician', TECHNICIAN);

    expect(await screen.findByText('You have no open tickets.')).toBeInTheDocument();
  });

  it('shows an error when the tickets cannot be loaded', async () => {
    fakeTechnicianApi({ override: () => ({ status: 500 }) });
    renderApp('/technician', TECHNICIAN);

    expect(await screen.findByRole('alert')).toHaveTextContent('Could not load the tickets.');
  });

  it('logs out on 401 and goes to the login page', async () => {
    fakeTechnicianApi({ override: () => ({ status: 401 }) });
    renderApp('/technician', TECHNICIAN);

    expect(await screen.findByRole('heading', { name: 'Log in' })).toBeInTheDocument();
    expect(sessionStorage.getItem('pedalpoint.token')).toBeNull();
  });
});

describe('Close a ticket', () => {
  it('closes a ticket: it leaves the list and the focus goes to the message', async () => {
    const fetchMock = fakeTechnicianApi();
    await openMyTickets();

    await userEvent.setup().click(screen.getByRole('button', { name: 'Close ticket 5 (EB-002)' }));

    const message = await screen.findByRole('status');
    expect(message).toHaveTextContent('Ticket 5 (EB-002) closed.');
    expect(message).toHaveFocus();
    const close = fetchMock.mock.calls.find(([, init]) => init?.method === 'POST')!;
    expect(close[0]).toBe('/api/technician/tickets/5/close');
    expect(authHeader(close[1])).toBe(`Bearer ${TECHNICIAN}`);
    const table = await screen.findByRole('table', { name: 'My tickets' });
    expect(within(table).queryByTestId('my-ticket-5')).not.toBeInTheDocument();
    expect(within(table).getByTestId('my-ticket-7')).toBeInTheDocument();
  });

  it('says when the ticket was closed after its deadline', async () => {
    fakeTechnicianApi();
    await openMyTickets();

    await userEvent.setup().click(screen.getByRole('button', { name: 'Close ticket 7 (EB-003)' }));

    expect(await screen.findByRole('status')).toHaveTextContent(
      'Ticket 7 (EB-003) closed after its deadline.',
    );
  });

  it.each([
    [409, { detail: 'The ticket is already closed' }, 'The ticket is already closed'],
    [403, { detail: 'This ticket is not assigned to you' }, 'This ticket is not assigned to you'],
    [403, undefined, NO_ACCESS],
    [404, { detail: 'Unknown ticket 5' }, 'Unknown ticket 5'],
    [500, undefined, 'Could not close the ticket. Please try again.'],
  ])('shows the error of a %i (%j)', async (status, body, error) => {
    fakeTechnicianApi({ override: (method) => (method === 'POST' ? { status, body } : undefined) });
    await openMyTickets();

    await userEvent.setup().click(screen.getByRole('button', { name: 'Close ticket 5 (EB-002)' }));

    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent(error);
    expect(alert).toHaveFocus();
    expect(screen.getByTestId('my-ticket-5')).toBeInTheDocument();
  });

  it('logs out on 401', async () => {
    fakeTechnicianApi({ override: (method) => (method === 'POST' ? { status: 401 } : undefined) });
    await openMyTickets();

    await userEvent.setup().click(screen.getByRole('button', { name: 'Close ticket 5 (EB-002)' }));

    expect(await screen.findByRole('heading', { name: 'Log in' })).toBeInTheDocument();
  });
});

describe('Access to the technician page', () => {
  it.each([['USER'], ['OPERATOR']])(
    'tells a %s that they have no access, without calling the API',
    async (role) => {
      const fetchMock = fakeTechnicianApi();
      renderApp('/technician', fakeJwt([role]));

      expect(await screen.findByRole('alert')).toHaveTextContent(NO_ACCESS);
      expect(fetchMock).not.toHaveBeenCalled();
    },
  );

  it('shows the same message when the backend answers 403 (the role changed since the login)', async () => {
    fakeTechnicianApi({ override: () => ({ status: 403 }) });
    renderApp('/technician', TECHNICIAN);

    expect(await screen.findByRole('alert')).toHaveTextContent(NO_ACCESS);
    expect(screen.queryByRole('table')).not.toBeInTheDocument();
  });
});

describe('"My tickets" link in the header', () => {
  it('is shown to a technician and opens the page', async () => {
    fakeTechnicianApi();
    renderApp('/hubs', TECHNICIAN);

    await userEvent.setup().click(await screen.findByRole('link', { name: 'My tickets' }));

    expect(await screen.findByRole('table', { name: 'My tickets' })).toBeInTheDocument();
  });

  it.each([['USER'], ['OPERATOR']])('is not shown to a %s', async (role) => {
    mockApi(() => ({ status: 200, body: [] }));
    renderApp('/hubs', fakeJwt([role]));

    await screen.findByRole('heading', { level: 1 });
    expect(screen.queryByRole('link', { name: 'My tickets' })).not.toBeInTheDocument();
  });
});

describe('Accessibility of the technician page (axe)', () => {
  it('has no violations with my tickets', async () => {
    fakeTechnicianApi();
    await openMyTickets();

    expect(await axeViolations()).toEqual([]);
  });

  it('has no violations with an error shown', async () => {
    fakeTechnicianApi({ override: (method) => (method === 'POST' ? { status: 409 } : undefined) });
    await openMyTickets();
    await userEvent.setup().click(screen.getByRole('button', { name: 'Close ticket 5 (EB-002)' }));
    await screen.findByRole('alert');

    expect(await axeViolations()).toEqual([]);
  });
});
