import { useState, type FormEvent } from 'react';
import { Link, Navigate, useNavigate } from 'react-router';
import { ApiError, register, type UserProfile } from '../api';
import { useAuth } from '../auth';
import { BikeMark } from '../BikeMark';
import {
  checkRegistration,
  normalizeEmail,
  PASSWORD_MAX_LENGTH,
  PASSWORD_MIN_LENGTH,
} from '../registration';
import type { LoginState } from './LoginPage';

export const EMAIL_TAKEN = 'This email is already registered. Log in instead.';
export const INVALID_DATA = `The account could not be created: check that the email ends in @ua.pt and the password has ${PASSWORD_MIN_LENGTH} to ${PASSWORD_MAX_LENGTH} characters.`;
const REGISTER_FAILED = 'Could not create the account. Please try again.';

function messageFor(e: unknown): string {
  if (e instanceof ApiError && e.status === 409) return EMAIL_TAKEN;
  if (e instanceof ApiError && e.status === 400) return INVALID_DATA;
  return REGISTER_FAILED;
}

export function RegisterPage() {
  const { token } = useAuth();
  const navigate = useNavigate();
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [profile, setProfile] = useState<UserProfile | ''>('');
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  if (token) {
    return <Navigate to="/hubs" replace />;
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const problem = checkRegistration(email, password, profile);
    // profile === '' is already a problem; the second test only narrows the type for register()
    if (problem !== null || profile === '') {
      setError(problem);
      return;
    }
    setError(null);
    setSubmitting(true);
    try {
      await register(normalizeEmail(email), password, profile);
      const state: LoginState = { registered: true };
      navigate('/login', { replace: true, state });
    } catch (e) {
      setError(messageFor(e));
      setSubmitting(false);
    }
  }

  return (
    <main className="login">
      <h1 className="login-brand">
        <BikeMark />
        PedalPoint
      </h1>
      <form id="register-form" className="card" onSubmit={handleSubmit} noValidate>
        <h2>Create an account</h2>
        <div className="field">
          <label htmlFor="register-email">Email (@ua.pt)</label>
          <input
            id="register-email"
            name="email"
            type="email"
            autoComplete="username"
            required
            value={email}
            onChange={(e) => setEmail(e.target.value)}
          />
        </div>
        <div className="field">
          <label htmlFor="register-password">Password</label>
          <input
            id="register-password"
            name="password"
            type="password"
            autoComplete="new-password"
            required
            aria-describedby="register-password-hint"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
          />
          <small id="register-password-hint" className="muted">
            {PASSWORD_MIN_LENGTH} to {PASSWORD_MAX_LENGTH} characters
          </small>
        </div>
        <div className="field">
          <label htmlFor="register-profile">I am</label>
          <select
            id="register-profile"
            name="profile"
            required
            value={profile}
            onChange={(e) => setProfile(e.target.value as UserProfile | '')}
          >
            <option value="">Choose…</option>
            <option value="STUDENT">Student</option>
            <option value="STAFF">Staff</option>
          </select>
        </div>
        {error && (
          <p id="register-error" role="alert" className="error">
            {error}
          </p>
        )}
        <button type="submit" id="register-submit" disabled={submitting}>
          {submitting ? 'Creating account…' : 'Create account'}
        </button>
      </form>
      <p>
        Already have an account?{' '}
        <Link to="/login" id="login-link">
          Log in
        </Link>
      </p>
    </main>
  );
}
