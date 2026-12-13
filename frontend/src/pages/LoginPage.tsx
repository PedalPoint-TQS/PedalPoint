import { useState, type FormEvent } from 'react';
import { Link, Navigate, useLocation, useNavigate } from 'react-router';
import { ApiError, login } from '../api';
import { useAuth } from '../auth';
import { BikeMark } from '../BikeMark';

export const INVALID_CREDENTIALS = 'Invalid email or password';
export const MISSING_CREDENTIALS = 'Enter your email and password';
const LOGIN_FAILED = 'Could not log in. Please try again.';
export const ACCOUNT_CREATED = 'Account created. You can log in now.';

/** What other pages pass to /login in the navigation state. */
export interface LoginState {
  from?: string;
  registered?: boolean;
}

export function LoginPage() {
  const { token, logIn } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  const state = location.state as LoginState | null;
  const from = state?.from ?? '/hubs';

  if (token) {
    return <Navigate to={from} replace />;
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (email.trim() === '' || password === '') {
      setError(MISSING_CREDENTIALS);
      return;
    }
    setError(null);
    setSubmitting(true);
    try {
      logIn(await login(email.trim(), password));
      navigate(from, { replace: true });
    } catch (e) {
      setError(e instanceof ApiError && e.status === 401 ? INVALID_CREDENTIALS : LOGIN_FAILED);
      setSubmitting(false);
    }
  }

  return (
    <main className="login">
      <h1 className="login-brand">
        <BikeMark />
        PedalPoint
      </h1>
      <form id="login-form" className="card" onSubmit={handleSubmit} noValidate>
        <h2>Log in</h2>
        {state?.registered && !error && (
          <p id="register-success" role="status" className="success">
            {ACCOUNT_CREATED}
          </p>
        )}
        <div className="field">
          <label htmlFor="login-email">Email</label>
          <input
            id="login-email"
            name="email"
            type="email"
            autoComplete="username"
            required
            value={email}
            onChange={(e) => setEmail(e.target.value)}
          />
        </div>
        <div className="field">
          <label htmlFor="login-password">Password</label>
          <input
            id="login-password"
            name="password"
            type="password"
            autoComplete="current-password"
            required
            value={password}
            onChange={(e) => setPassword(e.target.value)}
          />
        </div>
        {error && (
          <p id="login-error" role="alert" className="error">
            {error}
          </p>
        )}
        <button type="submit" id="login-submit" disabled={submitting}>
          {submitting ? 'Logging in…' : 'Log in'}
        </button>
      </form>
      <p>
        <Link to="/register" id="register-link">
          Create an account
        </Link>
      </p>
    </main>
  );
}
