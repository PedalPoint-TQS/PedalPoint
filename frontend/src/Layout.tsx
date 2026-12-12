import { Link, Outlet, useNavigate } from 'react-router';
import { useAuth } from './auth';
import { canManageFleet, canManageService, isTechnician } from './roles';

/** Header with the log out button, shown on the pages that need login. */
export function Layout() {
  const { logOut, roles } = useAuth();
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
        <nav aria-label="Main">
          <Link to="/hubs" id="nav-hubs">
            Hubs
          </Link>{' '}
          <Link to="/activity" id="nav-activity">
            My activity
          </Link>
          {canManageFleet(roles) && (
            <>
              {' '}
              <Link to="/operator" id="nav-fleet">
                Fleet
              </Link>
            </>
          )}
          {isTechnician(roles) && (
            <>
              {' '}
              <Link to="/technician" id="nav-tickets">
                My tickets
              </Link>
            </>
          )}
          {canManageService(roles) && (
            <>
              {' '}
              <Link to="/backoffice" id="nav-backoffice">
                Backoffice
              </Link>
            </>
          )}
        </nav>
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
