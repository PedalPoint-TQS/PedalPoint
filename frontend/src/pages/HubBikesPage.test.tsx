import { screen, within } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import type { Bike } from '../api';
import { mockApi, renderApp } from '../test/utils';
import { groupByType } from '../bikes';

const HUBS = [{ id: 1, name: 'Hub Crasto', capacity: 10 }];
const BIKES: Bike[] = [
  { id: 11, code: 'EB-001', type: 'E_BIKE', batteryLevel: 90 },
  { id: 12, code: 'CG-001', type: 'CARGO_E_BIKE', batteryLevel: 80 },
  { id: 13, code: 'EB-002', type: 'E_BIKE', batteryLevel: 40 },
];

function backend(bikes: unknown, bikesStatus = 200) {
  return mockApi((url) =>
    url === '/api/hubs'
      ? { status: 200, body: HUBS }
      : url === '/api/hubs/1/bikes'
        ? { status: bikesStatus, body: bikes }
        : { status: 404 },
  );
}

describe('Hub e-bikes page', () => {
  it('shows the available e-bikes grouped by type, in the API order', async () => {
    backend(BIKES);
    renderApp('/hubs/1', 'jwt-123');

    expect(await screen.findByRole('heading', { name: 'Hub Crasto' })).toBeInTheDocument();
    const eBikes = await screen.findByRole('region', { name: 'E-bikes (2)' });
    const cargo = screen.getByRole('region', { name: 'Cargo e-bikes (1)' });
    const eBikeItems = within(eBikes).getAllByRole('listitem');
    expect(eBikeItems.map((li) => li.textContent)).toEqual([
      'EB-001 · battery 90% Unlock',
      'EB-002 · battery 40% Unlock',
    ]);
    expect(within(cargo).getAllByRole('listitem')).toHaveLength(1);
    expect(cargo).toHaveTextContent('CG-001 · battery 80%');
  });

  it('only shows what the API lists: no group for a type without e-bikes', async () => {
    backend([BIKES[0]]);
    renderApp('/hubs/1', 'jwt-123');

    expect(await screen.findByRole('region', { name: 'E-bikes (1)' })).toBeInTheDocument();
    expect(screen.queryByRole('region', { name: /Cargo/ })).not.toBeInTheDocument();
    expect(screen.getAllByRole('listitem')).toHaveLength(1);
  });

  it('says when no e-bikes are available', async () => {
    backend([]);
    renderApp('/hubs/1', 'jwt-123');

    expect(
      await screen.findByText('No e-bikes are available at this hub right now.'),
    ).toBeInTheDocument();
    expect(screen.queryByRole('listitem')).not.toBeInTheDocument();
  });

  it('says when the hub does not exist (404)', async () => {
    backend(undefined, 404);
    renderApp('/hubs/1', 'jwt-123');

    expect(await screen.findByRole('alert')).toHaveTextContent('This hub does not exist.');
  });
});

describe('groupByType', () => {
  it('puts e-bikes first, then cargo, then any other type', () => {
    const unknown = { id: 99, code: 'X-1', type: 'TANDEM' } as unknown as Bike;
    const groups = groupByType([unknown, BIKES[1], BIKES[0]]);

    expect(groups.map(([type]) => type)).toEqual(['E_BIKE', 'CARGO_E_BIKE', 'TANDEM']);
  });
});
