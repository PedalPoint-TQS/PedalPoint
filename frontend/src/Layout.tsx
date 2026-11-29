import { Link, Outlet, useNavigate } from 'react-router';
import { useAuth } from './auth';

/** Header with the log out button, shown on the pages that need login. */
export function Layout() {
  const { logOut } = useAuth();
  const navigate = useNavigate();

  function handleLogOut() {
    logOut();
    navigate('/login', { replace: true });
  }

  return (
    <>
      <header className="app-header">
        <Link to="/hubs" className="app-title">
          PedalPoint
        </Link>
        <button type="button" id="logout-button" onClick={handleLogOut}>
          Log out
        </button>
      </header>
      <main>
        <Outlet />
      </main>
    </>
  );
}
