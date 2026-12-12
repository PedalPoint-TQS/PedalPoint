import { screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import './index.css';
import { fakeBackend } from './test/fakeBackend';
import { fakeJwt } from './test/jwt';
import { mockApi, renderApp } from './test/utils';

// PDP-51: the operator page's styles (index.css) must not change the look of the other pages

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

  it('leaves the booking fieldsets of the hub page as they were', async () => {
    fakeBackend({ hubs: [{ id: 1, name: 'Reitoria', capacity: 10 }], bikes: {} });
    renderApp('/hubs/1', 'jwt-123');

    const group = await screen.findByRole('group', { name: 'Book an e-bike' });
    expect(getComputedStyle(group).display).toBe('block');
  });

  it('leaves the select of the register page as it was', () => {
    renderApp('/register');

    const select = screen.getByRole('combobox');
    expect(getComputedStyle(select).paddingLeft).toBe('0px');
  });
});
