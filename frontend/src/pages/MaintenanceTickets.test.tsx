import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import type { FleetBike, Hub, Ticket } from '../api';
import { formatDateTime } from '../format';
import { axeViolations } from '../test/axe';
import { fakeJwt } from '../test/jwt';
import { authHeader, mockApi, renderApp } from '../test/utils';

// PDP-468: the maintenance tickets on the operator page: list the open ones, open one, assign one

const HUBS: Hub[] = [{ id: 1, name: 'Reitoria', capacity: 10 }];
const FLEET: FleetBike[] = [
  {
    id: 1,
    code: 'EB-001',
    type: 'E_BIKE',
    state: 'AVAILABLE',
    batteryLevel: 90,
    hubId: 1,
    hub: 'Reitoria',
  },
  {
    id: 2,
    code: 'EB-002',
    type: 'E_BIKE',
    state: 'MAINTENANCE',
    batteryLevel: 60,
    hubId: 1,
    hub: 'Reitoria',
  },
  {
    id: 3,
    code: 'EB-003',
    type: 'E_BIKE',
    state: 'MAINTENANCE',
    batteryLevel: 50,
    hubId: 1,
    hub: 'Reitoria',
  },
];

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
    technicianEmail: null,
    closedAt: null,
    outOfSla: false,
    slaBreached: false,
    ...overrides,
  };
}

// in the backend's order: critical first, then the nearest deadline
const TICKETS: Ticket[] = [
  ticket({
    id: 7,
    bikeId: 3,
    bikeCode: 'EB-003',
    type: 'BATTERY_SWAP',
    severity: 'CRITICAL',
    slaDeadline: '2026-12-09T09:00:00Z',
    technicianEmail: 'demo-technician@ua.pt',
    outOfSla: true,
  }),
  ticket({ id: 5 }),
];
const OPERATOR = fakeJwt(['OPERATOR']);
const NO_ACCESS = 'You do not have access to this page';

type Reply = { status: number; body?: unknown };

/**
 * An in-memory fleet with its open tickets: GET answers in the order the test gave (the order is the
 * backend's job, TicketApiIT); POST and PUT change it. `override` answers a request first.
 */
function fakeOperatorApi(
  options: {
    tickets?: Ticket[];
    override?: (method: string, url: string, body: unknown) => Reply | undefined;
  } = {},
) {
  const bikes = FLEET.map((b) => ({ ...b }));
  const tickets = (options.tickets ?? TICKETS).map((t) => ({ ...t }));
  return mockApi((url, init) => {
    const method = init.method ?? 'GET';
    const body: unknown = init.body ? JSON.parse(String(init.body)) : undefined;
    const overridden = options.override?.(method, url, body);
    if (overridden) return overridden;

    if (method === 'GET' && url === '/api/hubs') return { status: 200, body: HUBS };
    if (method === 'GET' && url === '/api/operator/bikes') return { status: 200, body: bikes };
    if (method === 'GET' && url === '/api/operator/tickets?status=OPEN') {
      return { status: 200, body: tickets.filter((t) => t.status === 'OPEN') };
    }
    if (method === 'POST' && url === '/api/operator/tickets') {
      const b = body as { bikeCode: string; type: Ticket['type']; severity: Ticket['severity'] };
      const bike = bikes.find((x) => x.code === b.bikeCode);
      if (!bike) return { status: 404, body: { detail: `Unknown e-bike ${b.bikeCode}` } };
      bike.state = 'MAINTENANCE';
      const opened = ticket({
        id: 20,
        bikeId: bike.id,
        bikeCode: bike.code,
        type: b.type,
        severity: b.severity,
      });
      tickets.push(opened);
      return { status: 201, body: opened };
    }
    const assign = url.match(/^\/api\/operator\/tickets\/(\d+)\/technician$/);
    if (method === 'PUT' && assign) {
      const t = tickets.find((x) => x.id === Number(assign[1]))!;
      t.technicianEmail = (body as { technicianEmail: string }).technicianEmail;
      return { status: 200, body: t };
    }
    return { status: 404 };
  });
}

function calls(fetchMock: ReturnType<typeof mockApi>, method: string, prefix: string) {
  return fetchMock.mock.calls.filter(
    ([url, init]) => (init?.method ?? 'GET') === method && String(url).startsWith(prefix),
  );
}

async function openTickets() {
  renderApp('/operator', OPERATOR);
  return screen.findByRole('table', { name: 'Open tickets' });
}

describe('Open tickets on the operator page', () => {
  it('lists the open tickets with e-bike, type, severity, deadline, technician and out of SLA, in the order of the API', async () => {
    const fetchMock = fakeOperatorApi();
    const table = await openTickets();

    const rows = within(table).getAllByRole('row').slice(1);
    expect(rows.map((r) => within(r).getByRole('rowheader').textContent)).toEqual(['#7', '#5']);
    const cells = (row: HTMLElement) =>
      within(row)
        .getAllByRole('cell')
        .slice(0, 6)
        .map((c) => c.textContent);
    expect(cells(rows[0])).toEqual([
      'EB-003',
      'Battery swap',
      'Critical',
      formatDateTime('2026-12-09T09:00:00Z'),
      'demo-technician@ua.pt',
      'Yes',
    ]);
    expect(cells(rows[1])).toEqual([
      'EB-002',
      'Repair',
      'Normal',
      formatDateTime('2026-12-13T09:00:00Z'),
      'Not assigned',
      'No',
    ]);
    const [[, init]] = calls(fetchMock, 'GET', '/api/operator/tickets?status=OPEN');
    expect(authHeader(init)).toBe(`Bearer ${OPERATOR}`);
  });

  it('says so when there is no open ticket', async () => {
    fakeOperatorApi({ tickets: [] });
    renderApp('/operator', OPERATOR);

    expect(await screen.findByText('No open tickets.')).toBeInTheDocument();
  });

  it('shows an error when the tickets cannot be loaded, and still shows the fleet', async () => {
    fakeOperatorApi({
      override: (method, url) =>
        method === 'GET' && url.startsWith('/api/operator/tickets') ? { status: 500 } : undefined,
    });
    renderApp('/operator', OPERATOR);

    expect(await screen.findByText('Could not load the tickets.')).toHaveAttribute('role', 'alert');
    expect(await screen.findByRole('table', { name: 'E-bikes' })).toBeInTheDocument();
  });
});

describe('Open a ticket', () => {
  it('sends the e-bike code, type, severity and description, then lists the ticket and the e-bike in MAINTENANCE', async () => {
    const fetchMock = fakeOperatorApi({ tickets: [] });
    renderApp('/operator', OPERATOR);
    await screen.findByText('No open tickets.');
    const user = userEvent.setup();

    await user.type(screen.getByLabelText('E-bike code'), ' EB-001 ');
    await user.selectOptions(screen.getByLabelText('Ticket type'), 'Battery swap');
    await user.selectOptions(screen.getByLabelText('Severity'), 'Critical');
    await user.type(screen.getByLabelText('Description (optional)'), 'Battery does not charge');
    await user.click(screen.getByRole('button', { name: 'Open ticket' }));

    const message = await screen.findByRole('status');
    expect(message).toHaveTextContent('Ticket 20 opened for EB-001.');
    expect(message).toHaveFocus();
    const [[, init]] = calls(fetchMock, 'POST', '/api/operator/tickets');
    expect(JSON.parse(String(init!.body))).toEqual({
      bikeCode: 'EB-001',
      type: 'BATTERY_SWAP',
      severity: 'CRITICAL',
      description: 'Battery does not charge',
    });
    const table = await screen.findByRole('table', { name: 'Open tickets' });
    expect(within(table).getByTestId('ticket-20')).toHaveTextContent('EB-001');
    expect(await screen.findByTestId('fleet-state-EB-001')).toHaveTextContent('Maintenance');
    expect(screen.getByLabelText('E-bike code')).toHaveValue('');
  });

  it('leaves the description out when it is empty', async () => {
    const fetchMock = fakeOperatorApi({ tickets: [] });
    renderApp('/operator', OPERATOR);
    await screen.findByText('No open tickets.');
    const user = userEvent.setup();

    await user.type(screen.getByLabelText('E-bike code'), 'EB-001');
    await user.type(screen.getByLabelText('Description (optional)'), '   ');
    await user.click(screen.getByRole('button', { name: 'Open ticket' }));

    await screen.findByRole('status');
    const [[, init]] = calls(fetchMock, 'POST', '/api/operator/tickets');
    expect(JSON.parse(String(init!.body))).toEqual({
      bikeCode: 'EB-001',
      type: 'REPAIR',
      severity: 'NORMAL',
    });
  });

  it.each([
    ['', 'x', 'Enter the e-bike code'],
    ['E'.repeat(21), 'x', 'The code can have at most 20 characters'],
    ['EB-001', 'x'.repeat(501), 'The description can have at most 500 characters'],
  ])(
    'rejects code "%s" with that description before calling the API',
    async (code, text, error) => {
      const fetchMock = fakeOperatorApi({ tickets: [] });
      renderApp('/operator', OPERATOR);
      await screen.findByText('No open tickets.');
      const user = userEvent.setup();

      if (code) await user.type(screen.getByLabelText('E-bike code'), code);
      await user.click(screen.getByLabelText('Description (optional)'));
      await user.paste(text);
      await user.click(screen.getByRole('button', { name: 'Open ticket' }));

      const alert = await screen.findByText(error);
      expect(alert).toHaveAttribute('role', 'alert');
      expect(alert).toHaveFocus();
      expect(calls(fetchMock, 'POST', '/api/operator/tickets')).toHaveLength(0);
    },
  );

  it.each([
    [409, { detail: 'The e-bike EB-001 is in use' }, 'The e-bike EB-001 is in use'],
    [404, { detail: 'Unknown e-bike EB-999' }, 'Unknown e-bike EB-999'],
    [403, undefined, NO_ACCESS],
    [500, undefined, 'Could not open the ticket. Please try again.'],
  ])('shows the error of a %i in the form', async (status, body, error) => {
    fakeOperatorApi({
      tickets: [],
      override: (method, url) =>
        method === 'POST' && url === '/api/operator/tickets' ? { status, body } : undefined,
    });
    renderApp('/operator', OPERATOR);
    await screen.findByText('No open tickets.');
    const user = userEvent.setup();

    await user.type(screen.getByLabelText('E-bike code'), 'EB-001');
    await user.click(screen.getByRole('button', { name: 'Open ticket' }));

    const form = screen.getByRole('form', { name: 'New ticket' });
    const alert = await within(form).findByRole('alert');
    expect(alert).toHaveTextContent(error);
    expect(alert).toHaveFocus();
  });
});

describe('Assign a ticket', () => {
  it('sends the technician email and shows the technician in the list', async () => {
    const fetchMock = fakeOperatorApi();
    await openTickets();
    const user = userEvent.setup();

    await user.type(
      screen.getByLabelText('Technician email for ticket 5 (EB-002)'),
      ' demo-technician@ua.pt ',
    );
    await user.click(screen.getByRole('button', { name: 'Assign ticket 5 (EB-002)' }));

    const message = await screen.findByRole('status');
    expect(message).toHaveTextContent('Ticket 5 (EB-002) assigned to demo-technician@ua.pt.');
    expect(message).toHaveFocus();
    const [[url, init]] = calls(fetchMock, 'PUT', '/api/operator/tickets/');
    expect(url).toBe('/api/operator/tickets/5/technician');
    expect(JSON.parse(String(init!.body))).toEqual({ technicianEmail: 'demo-technician@ua.pt' });
    expect(authHeader(init)).toBe(`Bearer ${OPERATOR}`);
    expect(await screen.findByTestId('ticket-technician-5')).toHaveTextContent(
      'demo-technician@ua.pt',
    );
  });

  it.each([
    ['', "Enter the technician's email"],
    ['sofia', 'Enter a valid email address'],
  ])('rejects the email "%s" before calling the API', async (email, error) => {
    const fetchMock = fakeOperatorApi();
    await openTickets();
    const user = userEvent.setup();

    if (email)
      await user.type(screen.getByLabelText('Technician email for ticket 5 (EB-002)'), email);
    await user.click(screen.getByRole('button', { name: 'Assign ticket 5 (EB-002)' }));

    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent(error);
    expect(alert).toHaveFocus();
    expect(calls(fetchMock, 'PUT', '/api/operator/tickets/')).toHaveLength(0);
  });

  it.each([
    [409, { detail: 'sofia@ua.pt is not a technician' }, 'sofia@ua.pt is not a technician'],
    [404, { detail: 'Unknown account nobody@ua.pt' }, 'Unknown account nobody@ua.pt'],
    [403, undefined, NO_ACCESS],
    [500, undefined, 'Could not assign the ticket. Please try again.'],
  ])('shows the error of a %i', async (status, body, error) => {
    fakeOperatorApi({
      override: (method) => (method === 'PUT' ? { status, body } : undefined),
    });
    await openTickets();
    const user = userEvent.setup();

    await user.type(screen.getByLabelText('Technician email for ticket 5 (EB-002)'), 'sofia@ua.pt');
    await user.click(screen.getByRole('button', { name: 'Assign ticket 5 (EB-002)' }));

    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent(error);
    expect(alert).toHaveFocus();
    expect(screen.getByTestId('ticket-technician-5')).toHaveTextContent('Not assigned');
  });

  it('logs out on 401', async () => {
    fakeOperatorApi({ override: (method) => (method === 'PUT' ? { status: 401 } : undefined) });
    await openTickets();
    const user = userEvent.setup();

    await user.type(screen.getByLabelText('Technician email for ticket 5 (EB-002)'), 'sofia@ua.pt');
    await user.click(screen.getByRole('button', { name: 'Assign ticket 5 (EB-002)' }));

    expect(await screen.findByRole('heading', { name: 'Log in' })).toBeInTheDocument();
    expect(sessionStorage.getItem('pedalpoint.token')).toBeNull();
  });
});

describe('Accessibility of the operator page (axe)', () => {
  it('has no violations with open tickets', async () => {
    fakeOperatorApi();
    await openTickets();
    await screen.findByRole('table', { name: 'E-bikes' });

    expect(await axeViolations()).toEqual([]);
  });

  it('has no violations with an error shown in the ticket form', async () => {
    fakeOperatorApi();
    await openTickets();
    await userEvent.setup().click(screen.getByRole('button', { name: 'Open ticket' }));
    await screen.findByText('Enter the e-bike code');

    expect(await axeViolations()).toEqual([]);
  });
});

describe('Tickets after an action', () => {
  it('loads the open tickets again after an e-bike is retired', async () => {
    const fetchMock = fakeOperatorApi({
      override: (method, url) =>
        method === 'POST' && url === '/api/operator/bikes/1/retire'
          ? { status: 200, body: { ...FLEET[0], state: 'RETIRED' } }
          : undefined,
    });
    await openTickets();
    const user = userEvent.setup();

    await user.click(screen.getByRole('button', { name: 'Retire EB-001' }));

    await waitFor(() =>
      expect(calls(fetchMock, 'GET', '/api/operator/tickets?status=OPEN')).toHaveLength(2),
    );
  });
});
