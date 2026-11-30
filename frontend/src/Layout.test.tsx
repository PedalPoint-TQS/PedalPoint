import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { mockApi, renderApp } from './test/utils';

describe('Log out', () => {
  it('clears the token and returns to the login page', async () => {
    mockApi(() => ({ status: 200, body: [{ id: 1, name: 'Hub Crasto', capacity: 10 }] }));
    renderApp('/hubs', 'jwt-123');
    await screen.findByRole('link', { name: 'Hub Crasto' });

    await userEvent.setup().click(screen.getByRole('button', { name: 'Log out' }));

    expect(screen.getByRole('heading', { name: 'Log in' })).toBeInTheDocument();
    expect(sessionStorage.getItem('pedalpoint.token')).toBeNull();
  });
});
