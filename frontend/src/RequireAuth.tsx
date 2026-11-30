import { Navigate, Outlet, useLocation } from 'react-router';
import { useAuth } from './auth';

/** Pages under this route need a token; without one the user goes to the login page. */
export function RequireAuth() {
  const { token } = useAuth();
  const location = useLocation();
  if (!token) {
    return <Navigate to="/login" replace state={{ from: location.pathname }} />;
  }
  return <Outlet />;
}
