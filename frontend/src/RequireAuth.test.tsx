import { screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { mockApi, renderApp } from './test/utils';

describe('Pages that need login', () => {
  it.each(['/hubs', '/hubs/1', '/somewhere-else'])(
    'redirect %s to the login page when there is no token',
    (path) => {
      const fetchMock = mockApi(() => ({ status: 200, body: [] }));
      renderApp(path);

      expect(screen.getByRole('heading', { name: 'Log in' })).toBeInTheDocument();
      expect(screen.queryByRole('button', { name: 'Log out' })).not.toBeInTheDocument();
      expect(fetchMock).not.toHaveBeenCalled();
    },
  );

  it('send the user to the login page when the API answers 401 (expired token)', async () => {
    mockApi(() => ({ status: 401 }));
    renderApp('/hubs', 'expired-token');

    expect(await screen.findByRole('heading', { name: 'Log in' })).toBeInTheDocument();
    expect(sessionStorage.getItem('pedalpoint.token')).toBeNull();
  });
});
