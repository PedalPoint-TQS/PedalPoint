import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import type { BikeState, FleetBike, Hub } from '../api';
import { fakeJwt } from '../test/jwt';
import { authHeader, mockApi, renderApp } from '../test/utils';

// PDP-51: the operator page to register, retire and reactivate e-bikes

const HUBS: Hub[] = [
  { id: 1, name: 'Reitoria', capacity: 10 },
  { id: 2, name: 'Biblioteca', capacity: 8 },
];
const FLEET: FleetBike[] = [
  {
    id: 1,
    code: 'EB-001',
    type: 'E_BIKE',
    state: 'AVAILABLE',
    batteryLevel: 90,
    hubId: 2,
    hub: 'Biblioteca',
  },
  {
    id: 2,
    code: 'EB-002',
    type: 'E_BIKE',
    state: 'RETIRED',
    batteryLevel: 40,
    hubId: 2,
    hub: 'Biblioteca',
  },
  {
    id: 3,
    code: 'EB-003',
    type: 'CARGO_E_BIKE',
    state: 'IN_USE',
    batteryLevel: 70,
    hubId: null,
    hub: null,
  },
];
const OPERATOR = fakeJwt(['OPERATOR']);
const NO_ACCESS = 'You do not have access to this page';

type Reply = { status: number; body?: unknown };

/**
 * An in-memory fleet: GET answers in the order the test gave (the order is the backend's job,
 * FleetApiIT), with the filters applied; POST changes it. `override` answers a request first.
 */
function fakeFleet(override?: (method: string, url: string, body: unknown) => Reply | undefined) {
  const bikes = FLEET.map((b) => ({ ...b }));
  const fetchMock = mockApi((url, init) => {
    const method = init.method ?? 'GET';
    const body: unknown = init.body ? JSON.parse(String(init.body)) : undefined;
    const overridden = override?.(method, url, body);
    if (overridden) return overridden;

    if (method === 'GET' && url === '/api/hubs') return { status: 200, body: HUBS };
    // the tickets section (PDP-468) is tested in MaintenanceTickets.test.tsx
    if (method === 'GET' && url.startsWith('/api/operator/tickets'))
      return { status: 200, body: [] };
    const [path, search = ''] = url.split('?');
    if (method === 'GET' && path === '/api/operator/bikes') {
      const query = new URLSearchParams(search);
      const hubId = query.get('hubId');
      const state = query.get('state');
      const shown = bikes.filter(
        (b) => (!hubId || b.hubId === Number(hubId)) && (!state || b.state === state),
      );
      return { status: 200, body: shown };
    }
    if (method === 'POST' && url === '/api/operator/bikes') {
      const b = body as {
        code: string;
        type: FleetBike['type'];
        hubId: number;
        batteryLevel: number;
      };
      const bike: FleetBike = {
        id: 100 + bikes.length,
        code: b.code,
        type: b.type,
        state: b.batteryLevel < 20 ? 'CHARGING' : 'AVAILABLE',
        batteryLevel: b.batteryLevel,
        hubId: b.hubId,
        hub: HUBS.find((h) => h.id === b.hubId)!.name,
      };
      bikes.push(bike);
      return { status: 201, body: bike };
    }
    const action = url.match(/^\/api\/operator\/bikes\/(\d+)\/(retire|reactivate)$/);
    if (method === 'POST' && action) {
      const bike = bikes.find((b) => b.id === Number(action[1]))!;
      bike.state = action[2] === 'retire' ? 'RETIRED' : 'AVAILABLE';
      return { status: 200, body: bike };
    }
    return { status: 404 };
  });
  return fetchMock;
}

function calls(fetchMock: ReturnType<typeof mockApi>, method: string, prefix: string) {
  return fetchMock.mock.calls.filter(
    ([url, init]) => (init?.method ?? 'GET') === method && String(url).startsWith(prefix),
  );
}

async function openFleet(token = OPERATOR) {
  renderApp('/operator', token);
  return screen.findByRole('table', { name: 'E-bikes' });
}

function row(code: string) {
  return screen.getByTestId(`fleet-bike-${code}`);
}

function stateOf(code: string): string | null {
  return screen.getByTestId(`fleet-state-${code}`).getAttribute('data-state');
}

async function fillRegister(fields: {
  code?: string;
  type?: string;
  battery?: string;
  hub?: string;
}) {
  const user = userEvent.setup();
  const form = screen.getByRole('form', { name: 'New e-bike' });
  if (fields.code !== undefined) {
    await user.clear(within(form).getByLabelText('Code'));
    if (fields.code) await user.type(within(form).getByLabelText('Code'), fields.code);
  }
  if (fields.type) await user.selectOptions(within(form).getByLabelText('Type'), fields.type);
  if (fields.battery !== undefined) {
    await user.clear(within(form).getByLabelText('Battery (%)'));
    if (fields.battery) await user.type(within(form).getByLabelText('Battery (%)'), fields.battery);
  }
  if (fields.hub) await user.selectOptions(within(form).getByLabelText('Hub'), fields.hub);
  await user.click(within(form).getByRole('button', { name: 'Register e-bike' }));
  return form;
}

describe('Scenario: Register an e-bike', () => {
  it('registers "EB-010" of type CARGO_E_BIKE at hub "Reitoria" and shows it in the fleet list as AVAILABLE', async () => {
    const fetchMock = fakeFleet();
    await openFleet();
    expect(screen.queryByTestId('fleet-bike-EB-010')).not.toBeInTheDocument();

    await fillRegister({ code: 'EB-010', type: 'Cargo e-bike', battery: '85', hub: 'Reitoria' });

    await waitFor(() => expect(stateOf('EB-010')).toBe('AVAILABLE'));
    expect(within(row('EB-010')).getByText('Cargo e-bike')).toBeInTheDocument();
    expect(within(row('EB-010')).getByText('Reitoria')).toBeInTheDocument();
    expect(within(row('EB-010')).getByText('85%')).toBeInTheDocument();
    const [post] = calls(fetchMock, 'POST', '/api/operator/bikes');
    expect(JSON.parse(String(post[1]!.body))).toEqual({
      code: 'EB-010',
      type: 'CARGO_E_BIKE',
      hubId: 1,
      batteryLevel: 85,
    });
    expect(authHeader(post[1])).toBe(`Bearer ${OPERATOR}`);
    expect(screen.getByText('EB-010 registered at Reitoria.')).toHaveAttribute('role', 'status');
    expect(document.activeElement).toHaveAttribute('id', 'fleet-message');
    // the form is ready for the next e-bike
    expect(screen.getByLabelText('Code')).toHaveValue('');
  });

  it('clears the filters after registering, so the new e-bike is in the list', async () => {
    fakeFleet();
    await openFleet();
    await userEvent.setup().selectOptions(screen.getByLabelText('Filter by state'), 'Retired');
    await waitFor(() => expect(screen.queryByTestId('fleet-bike-EB-001')).not.toBeInTheDocument());

    await fillRegister({ code: 'EB-010', hub: 'Reitoria' });

    await waitFor(() => expect(stateOf('EB-010')).toBe('AVAILABLE'));
    expect(screen.getByLabelText('Filter by state')).toHaveValue('');
    expect(screen.getByLabelText('Filter by hub')).toHaveValue('');
  });

  it('trims the code before sending it', async () => {
    const fetchMock = fakeFleet();
    await openFleet();

    await fillRegister({ code: '  EB-011 ', hub: 'Biblioteca' });

    await screen.findByTestId('fleet-bike-EB-011');
    const [post] = calls(fetchMock, 'POST', '/api/operator/bikes');
    expect(JSON.parse(String(post[1]!.body))).toMatchObject({ code: 'EB-011', hubId: 2 });
  });
});

describe('Scenario: An end user cannot open the operator page', () => {
  it.each([
    ['an end user', fakeJwt(['USER'])],
    ['a technician', fakeJwt(['TECHNICIAN'])],
    ['a token without roles', 'jwt-123'],
  ])(
    '%s sees "You do not have access to this page" and the fleet is not asked for',
    async (_, token) => {
      const fetchMock = fakeFleet();
      renderApp('/operator', token);

      expect(await screen.findByRole('alert')).toHaveTextContent(NO_ACCESS);
      expect(screen.queryByRole('table')).not.toBeInTheDocument();
      expect(screen.queryByRole('form', { name: 'New e-bike' })).not.toBeInTheDocument();
      expect(calls(fetchMock, 'GET', '/api/operator')).toHaveLength(0);
      expect(screen.queryByRole('link', { name: 'Fleet' })).not.toBeInTheDocument();
    },
  );

  it('shows the same message when the backend answers 403 (the role changed since the login)', async () => {
    fakeFleet((_method, url) =>
      url.startsWith('/api/operator/bikes') ? { status: 403 } : undefined,
    );
    renderApp('/operator', OPERATOR);

    expect(await screen.findByRole('alert')).toHaveTextContent(NO_ACCESS);
    expect(screen.queryByRole('form', { name: 'New e-bike' })).not.toBeInTheDocument();
  });
});

describe('Fleet link in the header', () => {
  it.each([['OPERATOR'], ['ADMIN']])('is shown to %s and opens the operator page', async (role) => {
    fakeFleet();
    renderApp('/hubs', fakeJwt([role]));

    await userEvent.setup().click(await screen.findByRole('link', { name: 'Fleet' }));

    expect(await screen.findByRole('heading', { level: 1, name: 'Fleet' })).toBeInTheDocument();
    expect(await screen.findByRole('table')).toBeInTheDocument();
  });

  it('is not shown to an end user', async () => {
    fakeFleet();
    renderApp('/hubs', fakeJwt(['USER']));

    await screen.findByRole('link', { name: 'Reitoria' });
    expect(screen.queryByRole('link', { name: 'Fleet' })).not.toBeInTheDocument();
  });
});

describe('Fleet list', () => {
  it('shows code, type, state, battery and hub in the order of the API, with the operator token', async () => {
    const fetchMock = fakeFleet();
    await openFleet();

    const headers = screen.getAllByRole('columnheader').map((h) => h.textContent);
    expect(headers).toEqual(['Code', 'Type', 'State', 'Battery', 'Hub', 'Action']);
    const codes = screen.getAllByRole('rowheader').map((h) => h.textContent);
    expect(codes).toEqual(['EB-001', 'EB-002', 'EB-003']);
    expect(within(row('EB-002')).getByText('Retired')).toBeInTheDocument();
    expect(within(row('EB-002')).getByText('40%')).toBeInTheDocument();
    // an e-bike in use is not parked at a hub
    expect(within(row('EB-003')).getByText('On a trip')).toBeInTheDocument();
    const [get] = calls(fetchMock, 'GET', '/api/operator/bikes');
    expect(get[0]).toBe('/api/operator/bikes');
    expect(authHeader(get[1])).toBe(`Bearer ${OPERATOR}`);
  });

  it('shows "Retire" on e-bikes that are not retired and "Reactivate" on retired ones, named with the code', async () => {
    fakeFleet();
    await openFleet();

    expect(within(row('EB-001')).getByRole('button')).toHaveAccessibleName('Retire EB-001');
    expect(within(row('EB-002')).getByRole('button')).toHaveAccessibleName('Reactivate EB-002');
    expect(within(row('EB-003')).getByRole('button')).toHaveAccessibleName('Retire EB-003');
  });

  it('is named by its heading, so screen readers announce "E-bikes"', async () => {
    fakeFleet();
    await openFleet();

    expect(screen.getByRole('table')).toHaveAccessibleName('E-bikes');
  });

  it('has the filters named apart from the register form fields', async () => {
    fakeFleet();
    await openFleet();

    // one control per name: "Hub" is only the register form's
    expect(screen.getAllByLabelText('Hub')).toHaveLength(1);
    expect(screen.getAllByLabelText('Filter by hub')).toHaveLength(1);
    expect(screen.getAllByLabelText('Filter by state')).toHaveLength(1);
  });

  it('says so when no e-bike matches', async () => {
    mockApi((url) => ({ status: 200, body: url === '/api/hubs' ? HUBS : [] }));
    renderApp('/operator', OPERATOR);

    expect(await screen.findByText('No e-bikes match.')).toBeInTheDocument();
  });

  it('shows an error when the fleet cannot be loaded', async () => {
    fakeFleet((_method, url) =>
      url.startsWith('/api/operator/bikes') ? { status: 500 } : undefined,
    );
    renderApp('/operator', OPERATOR);

    expect(await screen.findByRole('alert')).toHaveTextContent('Could not load the e-bikes.');
  });

  it('logs out on 401 and goes to the login page', async () => {
    fakeFleet((_method, url) =>
      url.startsWith('/api/operator/bikes') ? { status: 401 } : undefined,
    );
    renderApp('/operator', OPERATOR);

    expect(await screen.findByRole('heading', { name: 'Log in' })).toBeInTheDocument();
    expect(sessionStorage.getItem('pedalpoint.token')).toBeNull();
  });

  it('has a section for the maintenance tickets instead of the placeholder', async () => {
    fakeFleet();
    await openFleet();

    const tickets = screen.getByRole('region', { name: 'Maintenance tickets' });
    expect(await within(tickets).findByText('No open tickets.')).toBeInTheDocument();
    expect(tickets).not.toHaveTextContent('will appear here');
  });
});

describe('Filters', () => {
  it('asks the API for one hub, one state or both, and shows what it returns', async () => {
    const fetchMock = fakeFleet();
    await openFleet();
    const user = userEvent.setup();

    await user.selectOptions(screen.getByLabelText('Filter by hub'), 'Biblioteca');
    await waitFor(() => expect(screen.queryByTestId('fleet-bike-EB-003')).not.toBeInTheDocument());
    expect(screen.getByTestId('fleet-bike-EB-001')).toBeInTheDocument();

    await user.selectOptions(screen.getByLabelText('Filter by state'), 'Retired');
    await waitFor(() => expect(screen.queryByTestId('fleet-bike-EB-001')).not.toBeInTheDocument());
    expect(screen.getByTestId('fleet-bike-EB-002')).toBeInTheDocument();

    await user.selectOptions(screen.getByLabelText('Filter by hub'), 'All hubs');
    await screen.findByTestId('fleet-bike-EB-002');

    const urls = calls(fetchMock, 'GET', '/api/operator/bikes').map(([url]) => String(url));
    expect(urls).toEqual([
      '/api/operator/bikes',
      '/api/operator/bikes?hubId=2',
      '/api/operator/bikes?hubId=2&state=RETIRED',
      '/api/operator/bikes?state=RETIRED',
    ]);
  });

  it('lists every state of the e-bike life cycle', async () => {
    fakeFleet();
    await openFleet();

    const options = within(screen.getByLabelText('Filter by state')).getAllByRole('option');
    expect(options.map((o) => o.textContent)).toEqual([
      'All states',
      'Available',
      'Reserved',
      'In use',
      'Charging',
      'Maintenance',
      'Retired',
    ]);
  });
});

describe('Retire and reactivate', () => {
  /** One e-bike in `state`, the only one in the fleet. */
  function fleetOf(state: BikeState) {
    const bike: FleetBike = {
      id: 9,
      code: 'EB-009',
      type: 'E_BIKE',
      state,
      batteryLevel: 50,
      hubId: state === 'IN_USE' ? null : 1,
      hub: state === 'IN_USE' ? null : 'Reitoria',
    };
    return mockApi((url) => ({
      status: 200,
      body: url === '/api/hubs' ? HUBS : url.startsWith('/api/operator/tickets') ? [] : [bike],
    }));
  }

  it.each([['AVAILABLE'], ['CHARGING'], ['MAINTENANCE']] as [BikeState][])(
    'lets a %s e-bike be retired',
    async (state) => {
      fleetOf(state);
      await openFleet();

      const retire = screen.getByRole('button', { name: 'Retire EB-009' });
      expect(retire).toBeEnabled();
      expect(retire).not.toHaveAccessibleDescription();
    },
  );

  it.each([
    ['RESERVED', 'Reserved'],
    ['IN_USE', 'In use'],
  ] as [BikeState, string][])(
    'does not let a %s e-bike be retired and says why next to the button',
    async (state, reason) => {
      const fetchMock = fleetOf(state);
      await openFleet();

      const retire = screen.getByRole('button', { name: 'Retire EB-009' });
      expect(retire).toBeDisabled();
      expect(retire).toHaveAccessibleDescription(reason);
      expect(
        screen.getByTestId('fleet-bike-EB-009').querySelector('#retire-reason-EB-009'),
      ).toHaveTextContent(reason);
      await userEvent.setup().click(retire);
      expect(calls(fetchMock, 'POST', '/api/operator/bikes')).toHaveLength(0);
    },
  );

  it('retires an e-bike: it is RETIRED, gets "Reactivate" and the focus goes to the message', async () => {
    const fetchMock = fakeFleet();
    await openFleet();

    await userEvent.setup().click(screen.getByRole('button', { name: 'Retire EB-001' }));

    await waitFor(() => expect(stateOf('EB-001')).toBe('RETIRED'));
    expect(screen.getByRole('button', { name: 'Reactivate EB-001' })).toBeInTheDocument();
    expect(screen.getByText('EB-001 retired.')).toHaveAttribute('role', 'status');
    expect(document.activeElement).toHaveAttribute('id', 'fleet-message');
    expect(calls(fetchMock, 'POST', '/api/operator/bikes/1/retire')).toHaveLength(1);
  });

  it('reactivates a retired e-bike and says in which state it came back', async () => {
    const fetchMock = fakeFleet();
    await openFleet();

    await userEvent.setup().click(screen.getByRole('button', { name: 'Reactivate EB-002' }));

    await waitFor(() => expect(stateOf('EB-002')).toBe('AVAILABLE'));
    expect(screen.getByRole('button', { name: 'Retire EB-002' })).toBeInTheDocument();
    expect(screen.getByText('EB-002 reactivated: Available.')).toHaveAttribute('role', 'status');
    expect(document.activeElement).toHaveAttribute('id', 'fleet-message');
    expect(calls(fetchMock, 'POST', '/api/operator/bikes/2/reactivate')).toHaveLength(1);
  });

  it.each([
    // reserved by a user after the list was loaded: the backend has the last word
    ['Retire EB-001', '/api/operator/bikes/1/retire', 'This e-bike is reserved'],
    ['Reactivate EB-002', '/api/operator/bikes/2/reactivate', 'This hub is full'],
  ])(
    'shows the backend detail of a 409 for "%s" and moves the focus to it',
    async (name, path, detail) => {
      fakeFleet((method, url) =>
        method === 'POST' && url === path ? { status: 409, body: { detail } } : undefined,
      );
      await openFleet();

      await userEvent.setup().click(screen.getByRole('button', { name }));

      expect(await screen.findByRole('alert')).toHaveTextContent(detail);
      expect(document.activeElement).toHaveAttribute('id', 'fleet-error');
      expect(screen.queryByRole('status')).not.toBeInTheDocument();
    },
  );

  it('shows the access message on a 403 and a generic one on other errors', async () => {
    let status = 403;
    fakeFleet((method, url) =>
      method === 'POST' && url.endsWith('/retire') ? { status } : undefined,
    );
    await openFleet();
    const user = userEvent.setup();

    await user.click(screen.getByRole('button', { name: 'Retire EB-001' }));
    expect(await screen.findByRole('alert')).toHaveTextContent(NO_ACCESS);

    status = 500;
    await user.click(screen.getByRole('button', { name: 'Retire EB-001' }));
    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Could not retire the e-bike. Please try again.',
    );
    expect(stateOf('EB-001')).toBe('AVAILABLE');
  });

  it('logs out on 401', async () => {
    fakeFleet((method, url) =>
      method === 'POST' && url.endsWith('/retire') ? { status: 401 } : undefined,
    );
    await openFleet();

    await userEvent.setup().click(screen.getByRole('button', { name: 'Retire EB-001' }));

    expect(await screen.findByRole('heading', { name: 'Log in' })).toBeInTheDocument();
    expect(sessionStorage.getItem('pedalpoint.token')).toBeNull();
  });
});

describe('Register form', () => {
  it('says so when the hubs cannot be loaded and cannot be sent', async () => {
    const fetchMock = fakeFleet((_method, url) =>
      url === '/api/hubs' ? { status: 500 } : undefined,
    );
    await openFleet();

    const form = screen.getByRole('form', { name: 'New e-bike' });
    expect(within(form).getByRole('alert')).toHaveTextContent('Could not load the hubs.');
    expect(within(form).getByRole('button', { name: 'Register e-bike' })).toBeDisabled();
    // the fleet itself is still listed
    expect(screen.getByTestId('fleet-bike-EB-001')).toBeInTheDocument();
    expect(calls(fetchMock, 'POST', '/api/operator/bikes')).toHaveLength(0);
  });

  it('rejects a code longer than 20 characters with a message, without cutting what was typed', async () => {
    const fetchMock = fakeFleet();
    await openFleet();
    const tooLong = 'EB-' + '1'.repeat(18);

    await fillRegister({ code: tooLong, hub: 'Reitoria' });

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'The code can have at most 20 characters',
    );
    expect(screen.getByLabelText('Code')).toHaveValue(tooLong);
    expect(document.activeElement).toHaveAttribute('id', 'register-error');
    expect(calls(fetchMock, 'POST', '/api/operator/bikes')).toHaveLength(0);
  });

  it('accepts a code of exactly 20 characters', async () => {
    const fetchMock = fakeFleet();
    await openFleet();
    const longest = 'EB-' + '1'.repeat(17);

    await fillRegister({ code: longest, hub: 'Reitoria' });

    await screen.findByTestId(`fleet-bike-${longest}`);
    expect(calls(fetchMock, 'POST', '/api/operator/bikes')).toHaveLength(1);
  });

  it('groups its fields under a legend', async () => {
    fakeFleet();
    await openFleet();

    const group = screen.getByRole('group', { name: 'New e-bike' });
    for (const label of ['Code', 'Type', 'Battery (%)', 'Hub']) {
      expect(within(group).getByLabelText(label)).toBeInTheDocument();
    }
    // the hubs come from GET /api/hubs
    const hubs = within(within(group).getByLabelText('Hub')).getAllByRole('option');
    expect(hubs.map((o) => o.textContent)).toEqual(['Choose a hub', 'Reitoria', 'Biblioteca']);
  });

  it.each([
    [{ code: '', hub: 'Reitoria' }, 'Enter the e-bike code'],
    [{ code: '   ', hub: 'Reitoria' }, 'Enter the e-bike code'],
    [
      { code: 'EB-012', battery: '', hub: 'Reitoria' },
      'The battery must be a whole number from 0 to 100',
    ],
    [
      { code: 'EB-012', battery: '101', hub: 'Reitoria' },
      'The battery must be a whole number from 0 to 100',
    ],
    [
      { code: 'EB-012', battery: '-1', hub: 'Reitoria' },
      'The battery must be a whole number from 0 to 100',
    ],
    [
      { code: 'EB-012', battery: '12.5', hub: 'Reitoria' },
      'The battery must be a whole number from 0 to 100',
    ],
    [{ code: 'EB-012' }, 'Choose a hub'],
  ])('checks %j before calling the API: "%s"', async (fields, message) => {
    const fetchMock = fakeFleet();
    await openFleet();

    await fillRegister(fields);

    expect(await screen.findByRole('alert')).toHaveTextContent(message);
    expect(document.activeElement).toHaveAttribute('id', 'register-error');
    expect(calls(fetchMock, 'POST', '/api/operator/bikes')).toHaveLength(0);
  });

  it.each([['0'], ['100']])('accepts a battery of %s', async (battery) => {
    const fetchMock = fakeFleet();
    await openFleet();

    await fillRegister({ code: 'EB-013', battery, hub: 'Reitoria' });

    await screen.findByTestId('fleet-bike-EB-013');
    expect(calls(fetchMock, 'POST', '/api/operator/bikes')).toHaveLength(1);
  });

  it('moves the focus to the error again when the same error happens twice', async () => {
    fakeFleet();
    await openFleet();
    await fillRegister({ code: '', hub: 'Reitoria' });
    expect(document.activeElement).toHaveAttribute('id', 'register-error');

    await userEvent.setup().click(screen.getByLabelText('Code'));
    expect(document.activeElement).toHaveAttribute('id', 'register-code');
    await userEvent.setup().click(screen.getByRole('button', { name: 'Register e-bike' }));

    await waitFor(() => expect(document.activeElement).toHaveAttribute('id', 'register-error'));
  });

  it.each([
    [409, 'E-bike code already exists'],
    [409, 'This hub is full'],
    [400, 'Invalid request content.'],
  ])('shows the backend detail of a %s and keeps what was typed', async (status, detail) => {
    fakeFleet((method, url) =>
      method === 'POST' && url === '/api/operator/bikes' ? { status, body: { detail } } : undefined,
    );
    await openFleet();

    await fillRegister({ code: 'EB-001', hub: 'Biblioteca' });

    const form = screen.getByRole('form', { name: 'New e-bike' });
    expect(await within(form).findByRole('alert')).toHaveTextContent(detail);
    expect(document.activeElement).toHaveAttribute('id', 'register-error');
    expect(within(form).getByLabelText('Code')).toHaveValue('EB-001');
    expect(screen.queryByRole('status')).not.toBeInTheDocument();
  });

  it.each([
    [403, NO_ACCESS],
    [404, 'Could not register the e-bike. Please try again.'],
    [500, 'Could not register the e-bike. Please try again.'],
  ])('shows a message of its own for a %s', async (status, message) => {
    fakeFleet((method, url) =>
      method === 'POST' && url === '/api/operator/bikes' ? { status } : undefined,
    );
    await openFleet();

    await fillRegister({ code: 'EB-014', hub: 'Reitoria' });

    expect(await screen.findByRole('alert')).toHaveTextContent(message);
  });

  it('logs out on 401', async () => {
    fakeFleet((method, url) =>
      method === 'POST' && url === '/api/operator/bikes' ? { status: 401 } : undefined,
    );
    await openFleet();

    await fillRegister({ code: 'EB-014', hub: 'Reitoria' });

    expect(await screen.findByRole('heading', { name: 'Log in' })).toBeInTheDocument();
    expect(sessionStorage.getItem('pedalpoint.token')).toBeNull();
  });
});
