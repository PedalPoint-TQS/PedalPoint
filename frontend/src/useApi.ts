import { useCallback, useEffect, useState } from 'react';
import { useNavigate } from 'react-router';
import { ApiError } from './api';
import { useAuth } from './auth';

/** `detail` is the backend's problem detail of a failed call, when it has one (e.g. a 400). */
export type Load<T> =
  | { status: 'loading' }
  | { status: 'error'; httpStatus?: number; detail?: string }
  | { status: 'ok'; data: T };

type Settled<T> = { key: string; result: Exclude<Load<T>, { status: 'loading' }> };

/**
 * Runs an API call with the current token and returns its state. `deps` are the values the call
 * depends on; when they change, the state is 'loading' again until the new answer arrives.
 * A 401 means the token expired or is invalid: the user is logged out and sent to the login page.
 */
export function useApi<T>(call: (token: string | null) => Promise<T>, deps: unknown[]): Load<T> {
  const { token, logOut } = useAuth();
  const navigate = useNavigate();
  const key = JSON.stringify([token, ...deps]);
  const [settled, setSettled] = useState<Settled<T> | null>(null);

  useEffect(() => {
    let active = true;
    call(token).then(
      (data) => {
        if (active) setSettled({ key, result: { status: 'ok', data } });
      },
      (e: unknown) => {
        if (!active) return;
        if (e instanceof ApiError && e.status === 401) {
          logOut();
          navigate('/login', { replace: true });
          return;
        }
        const httpStatus = e instanceof ApiError ? e.status : undefined;
        const detail = e instanceof ApiError ? e.problem?.detail : undefined;
        setSettled({ key, result: { status: 'error', httpStatus, detail } });
      },
    );
    return () => {
      active = false;
    };
    // `key` holds the token and the caller's deps; `call` is a new function on every render
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key]);

  // an answer for older deps is not shown: until the new one arrives, the state is loading
  return settled?.key === key ? settled.result : { status: 'loading' };
}

/**
 * For actions (book, unlock, cancel, end): returns a function that runs an API call with the
 * current token. A 401 logs the user out, as in useApi; every error is rethrown for the page.
 */
export function useApiAction() {
  const { token, logOut } = useAuth();
  const navigate = useNavigate();
  return useCallback(
    async <T>(call: (token: string | null) => Promise<T>): Promise<T> => {
      try {
        return await call(token);
      } catch (e) {
        if (e instanceof ApiError && e.status === 401) {
          logOut();
          navigate('/login', { replace: true });
        }
        throw e;
      }
    },
    [token, logOut, navigate],
  );
}
