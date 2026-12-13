import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import type { Hub, Kpis, Metrics, UsageRules } from '../api';
import { fakeJwt } from '../test/jwt';
import { mockApi, renderApp } from '../test/utils';

// PDP-461: the backoffice of the university manager (rules, hub capacity, KPIs, technical metrics)

const MANAGER = fakeJwt(['CLIENT_MANAGER']);
const NO_ACCESS = 'You do not have access to this page';
const RULES: UsageRules = {
  maxTripDurationMinutes: 120,
  maxBookingAdvanceDays: 7,
  bookingGraceMinutes: 10,
  minBatteryToUse: 20,
  maxActiveBookings: 1,
};
const HUBS: Hub[] = [
  { id: 1, name: 'Reitoria', capacity: 10 },
  { id: 2, name: 'Biblioteca', capacity: 8 },
];
const KPIS: Kpis = {
  utilizationRate: 0.117,
  availabilityRate: 0.8,
  availabilityTarget: 0.9,
  tripsPerDay: [
    { date: '2026-12-01', count: 2 },
    { date: '2026-12-02', count: 0 },
  ],
  meanTimeToRepairHours: 14.2,
};
const METRICS: Metrics = { apiLatencyP95Ms: 182.4, errorRate: 0.004, telemetryLagP95Seconds: 1.25 };

type Reply = { status: number; body?: unknown };

/**
 * The client endpoints with good answers; `override` answers a request first (errors, missing
 * endpoints). The endpoints of PDP-477 (capacity) and PDP-465 (metrics) answer as specified.
 */
function fakeClientApi(
  override?: (method: string, url: string, body: unknown) => Reply | undefined,
) {
  return mockApi((url, init) => {
    const method = init.method ?? 'GET';
    const body: unknown = init.body ? JSON.parse(String(init.body)) : undefined;
    const overridden = override?.(method, url, body);
    if (overridden) return overridden;
    const path = url.split('?')[0];
    if (path === '/api/client/usage-rules' && method === 'GET') return { status: 200, body: RULES };
    if (path === '/api/client/usage-rules' && method === 'PUT') return { status: 200, body };
    if (path === '/api/hubs') return { status: 200, body: HUBS };
    const capacity = path.match(/^\/api\/client\/hubs\/(\d+)\/capacity$/);
    if (capacity && method === 'PUT') {
      const hub = HUBS.find((h) => h.id === Number(capacity[1]))!;
      return { status: 200, body: { ...hub, capacity: (body as { capacity: number }).capacity } };
    }
    if (path === '/api/client/kpis') return { status: 200, body: KPIS };
    if (path === '/api/client/metrics') return { status: 200, body: METRICS };
    return { status: 404 };
  });
}

function calls(fetchMock: ReturnType<typeof mockApi>, method: string, path: string) {
  return fetchMock.mock.calls.filter(
    ([url, init]) => String(url).split('?')[0] === path && (init?.method ?? 'GET') === method,
  );
}

function section(name: string) {
  return screen.getByRole('region', { name });
}

describe('Backoffice: access', () => {
  it.each([['CLIENT_MANAGER'], ['ADMIN']])(
    '%s sees the link and the four sections',
    async (role) => {
      fakeClientApi();
      renderApp('/backoffice', fakeJwt([role]));

      expect(screen.getByRole('link', { name: 'Backoffice' })).toHaveAttribute(
        'href',
        '/backoffice',
      );
      for (const name of ['Rules of use', 'Capacity of the hubs', 'KPIs', 'Technical metrics']) {
        expect(screen.getByRole('heading', { level: 2, name })).toBeInTheDocument();
      }
      expect(await screen.findByLabelText('Maximum trip duration (minutes)')).toHaveValue(120);
    },
  );

  it.each([['USER'], ['OPERATOR'], ['TECHNICIAN']])(
    '%s sees no link, a no-access message, and nothing is requested',
    (role) => {
      const fetchMock = fakeClientApi();
      renderApp('/backoffice', fakeJwt([role]));

      expect(screen.queryByRole('link', { name: 'Backoffice' })).not.toBeInTheDocument();
      expect(screen.getByRole('alert')).toHaveTextContent(NO_ACCESS);
      expect(fetchMock).not.toHaveBeenCalled();
    },
  );
});

describe('Backoffice: rules of use', () => {
  it('saves the changed rules and shows that they were saved', async () => {
    const fetchMock = fakeClientApi();
    renderApp('/backoffice', MANAGER);
    const user = userEvent.setup();
    const grace = await screen.findByLabelText('Time to pick up a booked e-bike (minutes)');

    await user.clear(grace);
    await user.type(grace, '5');
    await user.click(screen.getByRole('button', { name: 'Save the rules' }));

    expect(await within(section('Rules of use')).findByRole('status')).toHaveTextContent(
      'Rules saved.',
    );
    const [put] = calls(fetchMock, 'PUT', '/api/client/usage-rules');
    expect(JSON.parse(String(put[1]!.body))).toEqual({ ...RULES, bookingGraceMinutes: 5 });
  });

  it('shows the reason of a 400 from the backend in the form', async () => {
    fakeClientApi((method, url) =>
      method === 'PUT' && url === '/api/client/usage-rules'
        ? { status: 400, body: { detail: 'minBatteryToUse must be between 0 and 100' } }
        : undefined,
    );
    renderApp('/backoffice', MANAGER);
    const user = userEvent.setup();
    await screen.findByLabelText('Maximum trip duration (minutes)');

    await user.click(screen.getByRole('button', { name: 'Save the rules' }));

    expect(await within(section('Rules of use')).findByRole('alert')).toHaveTextContent(
      'minBatteryToUse must be between 0 and 100',
    );
  });

  it('does not send a rule that is not a whole number', async () => {
    const fetchMock = fakeClientApi();
    renderApp('/backoffice', MANAGER);
    const user = userEvent.setup();
    const battery = await screen.findByLabelText('Minimum battery to use an e-bike (%)');

    await user.clear(battery);
    await user.click(screen.getByRole('button', { name: 'Save the rules' }));

    expect(within(section('Rules of use')).getByRole('alert')).toHaveTextContent(
      'Enter a whole number for every rule',
    );
    expect(calls(fetchMock, 'PUT', '/api/client/usage-rules')).toHaveLength(0);
  });

  it('says when the rules cannot be loaded', async () => {
    fakeClientApi((_method, url) =>
      url === '/api/client/usage-rules' ? { status: 500 } : undefined,
    );
    renderApp('/backoffice', MANAGER);

    expect(await within(section('Rules of use')).findByRole('alert')).toHaveTextContent(
      'Could not load the rules.',
    );
  });
});

describe('Backoffice: capacity of the hubs', () => {
  it('changes the capacity of a hub', async () => {
    const fetchMock = fakeClientApi();
    renderApp('/backoffice', MANAGER);
    const user = userEvent.setup();
    const docks = await screen.findByLabelText('Biblioteca');

    await user.clear(docks);
    await user.type(docks, '12');
    await user.click(screen.getByRole('button', { name: 'Save the capacity of Biblioteca' }));

    expect(await within(section('Capacity of the hubs')).findByRole('status')).toHaveTextContent(
      'Biblioteca now has 12 docks.',
    );
    const [put] = calls(fetchMock, 'PUT', '/api/client/hubs/2/capacity');
    expect(JSON.parse(String(put[1]!.body))).toEqual({ capacity: 12 });
  });

  it.each([
    [400, 'Capacity must be greater than 0'],
    [409, 'The hub has 9 e-bikes'],
  ])('shows the reason of a %i', async (status, detail) => {
    fakeClientApi((method, url) =>
      method === 'PUT' && url.endsWith('/capacity') ? { status, body: { detail } } : undefined,
    );
    renderApp('/backoffice', MANAGER);
    const user = userEvent.setup();
    await screen.findByLabelText('Reitoria');

    await user.click(screen.getByRole('button', { name: 'Save the capacity of Reitoria' }));

    expect(await within(section('Capacity of the hubs')).findByRole('alert')).toHaveTextContent(
      `Reitoria: ${detail}`,
    );
  });

  it('says "Not available yet" while the endpoint does not exist (404)', async () => {
    fakeClientApi((method, url) =>
      method === 'PUT' && url.endsWith('/capacity') ? { status: 404 } : undefined,
    );
    renderApp('/backoffice', MANAGER);
    const user = userEvent.setup();
    await screen.findByLabelText('Reitoria');

    await user.click(screen.getByRole('button', { name: 'Save the capacity of Reitoria' }));

    const alert = await within(section('Capacity of the hubs')).findByRole('alert');
    expect(alert).toHaveTextContent('Reitoria: Not available yet');
    expect(alert).toHaveClass('note');
    expect(alert).not.toHaveClass('error');
  });
});

describe('Backoffice: KPIs', () => {
  afterEach(() => {
    vi.useRealTimers();
  });

  it('asks for the last 7 days by default, today included', async () => {
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(new Date(2026, 11, 10, 15, 0));
    const fetchMock = fakeClientApi();
    renderApp('/backoffice', MANAGER);

    await screen.findByTestId('kpi-utilization');
    const [request] = calls(fetchMock, 'GET', '/api/client/kpis');
    expect(String(request[0])).toBe('/api/client/kpis?from=2026-12-04&to=2026-12-10');
    expect(screen.getByLabelText('First day')).toHaveValue('2026-12-04');
    expect(screen.getByLabelText('Last day')).toHaveValue('2026-12-10');
  });

  it('shows the KPIs, the availability below the target and the trips per day', async () => {
    fakeClientApi();
    renderApp('/backoffice', MANAGER);

    expect(await screen.findByTestId('kpi-utilization')).toHaveTextContent('11.7%');
    const availability = screen.getByTestId('kpi-availability');
    expect(availability).toHaveTextContent('80.0% (target 90.0%) Below the target');
    expect(availability).toHaveClass('below-target');
    expect(screen.getByTestId('kpi-mttr')).toHaveTextContent('14.2 h');
    const table = screen.getByRole('table', { name: 'Trips per day' });
    const rows = within(table)
      .getAllByRole('row')
      .slice(1)
      .map((row) => [
        within(row).getByRole('rowheader').textContent,
        within(row).getByRole('cell').textContent,
      ]);
    expect(rows).toEqual([
      ['1 Dec 2026', '2'],
      ['2 Dec 2026', '0'],
    ]);
  });

  it('does not highlight an availability at or above the target', async () => {
    fakeClientApi((_method, url) =>
      url.startsWith('/api/client/kpis')
        ? { status: 200, body: { ...KPIS, availabilityRate: 0.9 } }
        : undefined,
    );
    renderApp('/backoffice', MANAGER);

    const availability = await screen.findByTestId('kpi-availability');
    expect(availability).not.toHaveClass('below-target');
    expect(availability).not.toHaveTextContent('Below the target');
  });

  it('shows "No data" for the null values', async () => {
    fakeClientApi((_method, url) =>
      url.startsWith('/api/client/kpis')
        ? {
            status: 200,
            body: {
              ...KPIS,
              utilizationRate: null,
              availabilityRate: null,
              meanTimeToRepairHours: null,
            },
          }
        : undefined,
    );
    renderApp('/backoffice', MANAGER);

    expect(await screen.findByTestId('kpi-utilization')).toHaveTextContent('No data');
    expect(screen.getByTestId('kpi-availability')).toHaveTextContent('No data (target 90.0%)');
    expect(screen.getByTestId('kpi-availability')).not.toHaveClass('below-target');
    expect(screen.getByTestId('kpi-mttr')).toHaveTextContent('No data');
  });

  it('asks for the chosen period and shows the reason of a 400', async () => {
    const fetchMock = fakeClientApi((_method, url) =>
      url === '/api/client/kpis?from=2026-12-05&to=2026-12-01'
        ? { status: 400, body: { detail: 'The start of the period cannot be after its end' } }
        : undefined,
    );
    renderApp('/backoffice', MANAGER);
    const user = userEvent.setup();
    await screen.findByTestId('kpi-utilization');

    await user.clear(screen.getByLabelText('First day'));
    await user.type(screen.getByLabelText('First day'), '2026-12-05');
    await user.clear(screen.getByLabelText('Last day'));
    await user.type(screen.getByLabelText('Last day'), '2026-12-01');
    await user.click(screen.getByRole('button', { name: 'Show' }));

    expect(await within(section('KPIs')).findByRole('alert')).toHaveTextContent(
      'The start of the period cannot be after its end',
    );
    expect(String(calls(fetchMock, 'GET', '/api/client/kpis').at(-1)![0])).toBe(
      '/api/client/kpis?from=2026-12-05&to=2026-12-01',
    );
  });

  it('asks for both days before sending', async () => {
    const fetchMock = fakeClientApi();
    renderApp('/backoffice', MANAGER);
    const user = userEvent.setup();
    await screen.findByTestId('kpi-utilization');

    await user.clear(screen.getByLabelText('First day'));
    await user.click(screen.getByRole('button', { name: 'Show' }));

    expect(within(section('KPIs')).getByRole('alert')).toHaveTextContent(
      'Choose the first and the last day',
    );
    expect(calls(fetchMock, 'GET', '/api/client/kpis')).toHaveLength(1);
  });
});

describe('Backoffice: technical metrics', () => {
  it('shows the metrics', async () => {
    fakeClientApi();
    renderApp('/backoffice', MANAGER);

    expect(await screen.findByTestId('metric-latency')).toHaveTextContent('182 ms');
    expect(screen.getByTestId('metric-error-rate')).toHaveTextContent('0.4%');
    expect(screen.getByTestId('metric-telemetry-lag')).toHaveTextContent('1.3 s');
  });

  it('shows "No data" for a metric without a measure', async () => {
    fakeClientApi((_method, url) =>
      url === '/api/client/metrics'
        ? {
            status: 200,
            body: { apiLatencyP95Ms: null, errorRate: null, telemetryLagP95Seconds: null },
          }
        : undefined,
    );
    renderApp('/backoffice', MANAGER);

    expect(await screen.findByTestId('metric-latency')).toHaveTextContent('No data');
    expect(screen.getByTestId('metric-error-rate')).toHaveTextContent('No data');
    expect(screen.getByTestId('metric-telemetry-lag')).toHaveTextContent('No data');
  });

  it.each([
    [404, 'Not available yet', 'note'],
    [500, 'Could not load the metrics.', 'error'],
  ])('a %i shows a short message', async (status, message, kind) => {
    fakeClientApi((_method, url) => (url === '/api/client/metrics' ? { status } : undefined));
    renderApp('/backoffice', MANAGER);

    const alert = await within(section('Technical metrics')).findByRole('alert');
    expect(alert).toHaveTextContent(message);
    // "Not available yet" is a neutral note, a real failure stays an error (PDP-478)
    expect(alert).toHaveClass(kind);
  });
});

describe('Backoffice: each section on its own', () => {
  it('shows the KPIs and the hubs when the other sections fail', async () => {
    fakeClientApi((_method, url) => {
      if (url === '/api/client/usage-rules') return { status: 500 };
      if (url === '/api/client/metrics') return { status: 404 };
      return undefined;
    });
    renderApp('/backoffice', MANAGER);

    expect(await screen.findByTestId('kpi-utilization')).toHaveTextContent('11.7%');
    expect(await screen.findByLabelText('Reitoria')).toHaveValue(10);
    await waitFor(() =>
      expect(within(section('Rules of use')).getByRole('alert')).toHaveTextContent(
        'Could not load the rules.',
      ),
    );
    expect(within(section('Technical metrics')).getByRole('alert')).toHaveTextContent(
      'Not available yet',
    );
  });

  it('shows the no-access message in a section when the backend answers 403', async () => {
    fakeClientApi((_method, url) => (url === '/api/client/metrics' ? { status: 403 } : undefined));
    renderApp('/backoffice', MANAGER);

    expect(await within(section('Technical metrics')).findByRole('alert')).toHaveTextContent(
      NO_ACCESS,
    );
    expect(await screen.findByTestId('kpi-utilization')).toBeInTheDocument();
  });
});
