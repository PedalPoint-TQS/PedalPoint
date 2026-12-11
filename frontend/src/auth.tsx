import { createContext, useCallback, useContext, useMemo, useState, type ReactNode } from 'react';
import { rolesOf } from './roles';

// The JWT lives in React state, mirrored to sessionStorage so a page reload keeps the session.
// sessionStorage is cleared when the tab closes; nothing is written to localStorage or cookies.
const TOKEN_KEY = 'pedalpoint.token';

interface AuthContextValue {
  token: string | null;
  /** The roles in the token (the "roles" claim); only used to choose what the UI shows. */
  roles: string[];
  logIn: (token: string) => void;
  logOut: () => void;
}

const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [token, setToken] = useState<string | null>(() => sessionStorage.getItem(TOKEN_KEY));

  const logIn = useCallback((newToken: string) => {
    sessionStorage.setItem(TOKEN_KEY, newToken);
    setToken(newToken);
  }, []);

  const logOut = useCallback(() => {
    sessionStorage.removeItem(TOKEN_KEY);
    setToken(null);
  }, []);

  const value = useMemo(
    () => ({ token, roles: rolesOf(token), logIn, logOut }),
    [token, logIn, logOut],
  );
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

// eslint-disable-next-line react-refresh/only-export-components
export function useAuth(): AuthContextValue {
  const value = useContext(AuthContext);
  if (!value) {
    throw new Error('useAuth must be used inside <AuthProvider>');
  }
  return value;
}
