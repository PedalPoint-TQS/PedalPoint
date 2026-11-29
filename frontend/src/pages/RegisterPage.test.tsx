import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { mockApi, renderApp } from '../test/utils';

interface Form {
  email?: string;
  password?: string;
  profile?: 'Student' | 'Staff';
}

async function fillAndSubmit({ email, password, profile }: Form) {
  const user = userEvent.setup();
  if (email) await user.type(screen.getByLabelText('Email (@ua.pt)'), email);
  if (password) await user.type(screen.getByLabelText('Password'), password);
  if (profile) await user.selectOptions(screen.getByLabelText('I am'), profile);
  await user.click(screen.getByRole('button', { name: 'Create account' }));
}

const VALID: Form = { email: 'ana@ua.pt', password: 'Secret123!', profile: 'Student' };

function errorShown() {
  const alert = screen.getByRole('alert');
  expect(alert).toHaveAttribute('id', 'register-error');
  return alert;
}

describe('Register page', () => {
  it('creates the account and opens the login page with a success message', async () => {
    const fetchMock = mockApi(() => ({
      status: 201,
      body: { id: 1, email: 'ana@ua.pt', role: 'USER', profile: 'STAFF' },
    }));
    renderApp('/register');

    await fillAndSubmit({ email: ' Ana@UA.pt ', password: 'Secret123!', profile: 'Staff' });

    expect(await screen.findByRole('heading', { name: 'Log in' })).toBeInTheDocument();
    expect(screen.getByRole('status')).toHaveTextContent('Account created. You can log in now.');
    expect(screen.getByRole('status')).toHaveAttribute('id', 'register-success');
    expect(fetchMock).toHaveBeenCalledTimes(1);
    const [url, init] = fetchMock.mock.calls[0];
    expect(url).toBe('/api/auth/register');
    expect(init?.method).toBe('POST');
    expect(JSON.parse(String(init?.body))).toEqual({
      email: 'ana@ua.pt',
      password: 'Secret123!',
      profile: 'STAFF',
    });
  });

  it.each<[string, Form, string]>([
    ['all fields are empty', {}, 'Enter your email and password'],
    ['the email is empty', { ...VALID, email: undefined }, 'Enter your email and password'],
    ['the email is only spaces', { ...VALID, email: '   ' }, 'Enter your email and password'],
    ['the password is empty', { ...VALID, password: undefined }, 'Enter your email and password'],
    ['the email is not @ua.pt', { ...VALID, email: 'ana@gmail.com' }, 'Use your @ua.pt email'],
    ['the email is a ua.pt subdomain', { ...VALID, email: 'ana@det.ua.pt' }, 'Use your @ua.pt'],
    ['the email has no local part', { ...VALID, email: '@ua.pt' }, 'Use your @ua.pt email'],
    ['the password has 7 characters', { ...VALID, password: 'a'.repeat(7) }, 'between 8 and 72'],
    ['the password has 73 characters', { ...VALID, password: 'a'.repeat(73) }, 'between 8 and 72'],
    ['no profile is chosen', { ...VALID, profile: undefined }, 'student or staff'],
  ])('does not call the API when %s', async (_case, form, message) => {
    const fetchMock = mockApi(() => ({ status: 201, body: {} }));
    renderApp('/register');

    await fillAndSubmit(form);

    expect(errorShown()).toHaveTextContent(message);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it.each([8, 72])('accepts a password with %i characters', async (length) => {
    const fetchMock = mockApi(() => ({ status: 201, body: {} }));
    renderApp('/register');

    await fillAndSubmit({ ...VALID, password: 'a'.repeat(length) });

    expect(await screen.findByRole('heading', { name: 'Log in' })).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it.each<[number, string]>([
    [409, 'This email is already registered. Log in instead.'],
    [400, 'check that the email ends in @ua.pt and the password has 8 to 72 characters'],
    [500, 'Could not create the account. Please try again.'],
    [503, 'Could not create the account. Please try again.'],
  ])('maps a %i from the backend to a clear message', async (status, message) => {
    mockApi(() => ({ status, body: { status, detail: 'from the backend' } }));
    renderApp('/register');

    await fillAndSubmit(VALID);

    expect(await screen.findByRole('alert')).toHaveTextContent(message);
    expect(errorShown()).not.toHaveTextContent('from the backend');
    expect(screen.getByRole('heading', { name: 'Create an account' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Create account' })).toBeEnabled();
  });

  it('shows the generic message when the backend cannot be reached', async () => {
    mockApi(() => {
      throw new TypeError('Failed to fetch');
    });
    renderApp('/register');

    await fillAndSubmit(VALID);

    expect(await screen.findByRole('alert')).toHaveTextContent('Could not create the account');
  });

  it('links to the login page and back', async () => {
    mockApi(() => ({ status: 200, body: [] }));
    renderApp('/login');
    const user = userEvent.setup();

    await user.click(screen.getByRole('link', { name: 'Create an account' }));
    expect(screen.getByRole('heading', { name: 'Create an account' })).toBeInTheDocument();

    await user.click(screen.getByRole('link', { name: 'Log in' }));
    expect(screen.getByRole('heading', { name: 'Log in' })).toBeInTheDocument();
    expect(screen.queryByRole('status')).not.toBeInTheDocument();
  });

  it('is public, and a logged-in user goes to the hubs instead', async () => {
    mockApi(() => ({ status: 200, body: [] }));
    renderApp('/register', 'jwt-123');

    expect(await screen.findByRole('heading', { name: 'Hubs' })).toBeInTheDocument();
  });
});
