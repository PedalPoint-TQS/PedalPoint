import { screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import './index.css';
import { fakeBackend } from './test/fakeBackend';
import { fakeJwt } from './test/jwt';
import { mockApi, renderApp } from './test/utils';

// PDP-478: one theme for every page (index.css); PDP-51: the operator page keeps its grid, selects and table

describe('index.css', () => {
  it('lays out the operator page fieldsets as a grid and styles its selects and table', async () => {
    const bike = {
      id: 1,
      code: 'EB-001',
      type: 'E_BIKE',
      state: 'AVAILABLE',
      batteryLevel: 90,
      hubId: 1,
      hub: 'Reitoria',
    };
    mockApi((url) => ({
      status: 200,
      body:
        url === '/api/hubs'
          ? [{ id: 1, name: 'Reitoria', capacity: 10 }]
          : url.startsWith('/api/operator/tickets')
            ? []
            : [bike],
    }));
    renderApp('/operator', fakeJwt(['OPERATOR']));
    const table = await screen.findByRole('table', { name: 'E-bikes' });

    const group = screen.getByRole('group', { name: 'New e-bike' });
    expect(getComputedStyle(group).display).toBe('grid');
    // 0.6rem at the 16px root size
    expect(getComputedStyle(screen.getByLabelText('Type')).paddingLeft).toBe('9.6px');
    expect(getComputedStyle(table).borderCollapse).toBe('collapse');
  });

  it('lays out the booking fieldsets of the hub page as a grid too, inside a card', async () => {
    fakeBackend({ hubs: [{ id: 1, name: 'Reitoria', capacity: 10 }], bikes: {} });
    renderApp('/hubs/1', 'jwt-123');

    const group = await screen.findByRole('group', { name: 'Book an e-bike' });
    expect(getComputedStyle(group).display).toBe('grid');
    expect(screen.getByRole('form', { name: 'Book an e-bike' })).toHaveClass('card');
  });

  it('styles the select of the register page like the other fields', () => {
    renderApp('/register');

    const select = screen.getByRole('combobox');
    expect(getComputedStyle(select).paddingLeft).toBe('9.6px');
  });

  it('shows the state of an e-bike as a label that keeps its text', async () => {
    mockApi((url) => ({
      status: 200,
      body:
        url === '/api/hubs'
          ? [{ id: 1, name: 'Reitoria', capacity: 10 }]
          : url.startsWith('/api/operator/tickets')
            ? []
            : [
                {
                  id: 1,
                  code: 'EB-001',
                  type: 'E_BIKE',
                  state: 'MAINTENANCE',
                  batteryLevel: 90,
                  hubId: 1,
                  hub: 'Reitoria',
                },
              ],
    }));
    renderApp('/operator', fakeJwt(['OPERATOR']));

    const state = await screen.findByTestId('fleet-state-EB-001');
    const label = state.querySelector('.badge');
    expect(label).toHaveTextContent('Maintenance');
    expect(getComputedStyle(label!).display).toBe('inline-block');
  });
});
