import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { mockApi, renderApp } from '../test/utils';

const HUBS = [{ id: 1, name: 'Hub Crasto', capacity: 10 }];

async function fillAndSubmit(email: string, password: string) {
  const user = userEvent.setup();
  await user.type(screen.getByLabelText('Email'), email);
  await user.type(screen.getByLabelText('Password'), password);
  await user.click(screen.getByRole('button', { name: 'Log in' }));
}

describe('Login page', () => {
  it('logs in, keeps the token in the session and opens the hubs page', async () => {
    const fetchMock = mockApi((url) =>
      url === '/api/auth/login'
        ? { status: 200, body: { accessToken: 'jwt-123', tokenType: 'Bearer', expiresIn: 3600 } }
        : { status: 200, body: HUBS },
    );
    renderApp('/login');

    await fillAndSubmit(' ana@ua.pt ', 'Secret123!');

    expect(await screen.findByRole('heading', { name: 'Hubs' })).toBeInTheDocument();
    expect(sessionStorage.getItem('pedalpoint.token')).toBe('jwt-123');
    const [url, init] = fetchMock.mock.calls[0];
    expect(url).toBe('/api/auth/login');
    expect(init?.method).toBe('POST');
    expect(JSON.parse(String(init?.body))).toEqual({ email: 'ana@ua.pt', password: 'Secret123!' });
  });

  it('shows "Invalid email or password" on 401 and stays on the login page', async () => {
    mockApi(() => ({ status: 401, body: { status: 401, detail: 'Invalid email or password' } }));
    renderApp('/login');

    await fillAndSubmit('ana@ua.pt', 'wrong-password');

    expect(await screen.findByRole('alert')).toHaveTextContent('Invalid email or password');
    expect(screen.getByRole('heading', { name: 'Log in' })).toBeInTheDocument();
    expect(sessionStorage.getItem('pedalpoint.token')).toBeNull();
  });

  it('shows a generic message when the login fails for another reason', async () => {
    mockApi(() => ({ status: 500 }));
    renderApp('/login');

    await fillAndSubmit('ana@ua.pt', 'Secret123!');

    expect(await screen.findByRole('alert')).toHaveTextContent('Could not log in');
  });

  it('returns to the page that asked for login', async () => {
    mockApi((url) =>
      url === '/api/auth/login'
        ? { status: 200, body: { accessToken: 'jwt-123', tokenType: 'Bearer', expiresIn: 3600 } }
        : url === '/api/hubs'
          ? { status: 200, body: HUBS }
          : { status: 200, body: [] },
    );
    renderApp('/hubs/1');

    await fillAndSubmit('ana@ua.pt', 'Secret123!');

    expect(await screen.findByRole('heading', { name: 'Hub Crasto' })).toBeInTheDocument();
  });

  it.each([
    ['both fields are empty', '', ''],
    ['the email is empty', '', 'Secret123!'],
    ['the email is only spaces', '   ', 'Secret123!'],
    ['the password is empty', 'ana@ua.pt', ''],
  ])('does not call the API when %s', async (_case, email, password) => {
    const fetchMock = mockApi(() => ({ status: 200, body: {} }));
    renderApp('/login');
    const user = userEvent.setup();

    if (email) await user.type(screen.getByLabelText('Email'), email);
    if (password) await user.type(screen.getByLabelText('Password'), password);
    await user.click(screen.getByRole('button', { name: 'Log in' }));

    const alert = screen.getByRole('alert');
    expect(alert).toHaveTextContent('Enter your email and password');
    expect(alert).toHaveAttribute('id', 'login-error');
    expect(fetchMock).not.toHaveBeenCalled();
  });
});
